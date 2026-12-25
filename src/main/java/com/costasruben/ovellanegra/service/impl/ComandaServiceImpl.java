package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.AnularLineaRequest;
import com.costasruben.ovellanegra.dto.AvanceLinea;
import com.costasruben.ovellanegra.dto.AvancesRequest;
import com.costasruben.ovellanegra.enums.AccionLinea;
import com.costasruben.ovellanegra.dto.CambiarEstadoLineasRequest;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Curso;
import com.costasruben.ovellanegra.enums.ParteMenu;
import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.dto.LineaComandaDto;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.InventarioService;
import com.costasruben.ovellanegra.service.MenuService;
import com.costasruben.ovellanegra.service.OpcionesService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import jakarta.persistence.LockModeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.repository.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ComandaServiceImpl implements ComandaService {

    /** Una venta rápida que nadie marcó como recogida deja la pantalla de cocina pasado este tiempo. */
    private static final Duration POR_RECOGER = Duration.ofHours(3);

    private final ComandaRepository      comandaRepository;
    private final MesaRepository         mesaRepository;
    private final PlatoRepository        platoRepository;
    private final LineaComandaRepository lineaComandaRepository;
    private final InventarioService      inventarioService;
    // El inventario es un módulo por restaurante: solo se descuenta stock si lo tiene activo.
    private final ModuloInventarioGuard  moduloInventario;
    private final TiempoRealPublisher    tiempoReal;
    private final PagoLineaRepository    pagoLineaRepository;
    private final TicketRepository       ticketRepository;
    private final LineaAnuladaRepository lineaAnuladaRepository;
    private final OpcionesService        opciones;
    private final MenuService            menus;
    private final EntityManager          em;

    @Override
    @Transactional
    public ComandaDto crearComanda(CrearComandaRequest request) {
        // Bloquear la mesa: dos TPV pidiendo a la vez para ella no crean dos comandas activas.
        Mesa mesa = mesaRepository.bloquear(request.getMesaId())
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + request.getMesaId()));
        bloquearContados(request.getLineas().stream().flatMap(l -> Stream.concat(Stream.of(l.getPlatoId()),
                l.getMenu() == null ? Stream.of() : l.getMenu().stream().map(CrearComandaRequest.EleccionMenu::getPlatoId))));

        // Una mesa tiene una comanda activa (más si se han juntado mesas): si ya existe, el pedido
        // es un "sigue" y sus líneas se añaden a la última en vez de crear una
        // fila nueva. No se bloquea si la mesa está ESPERANDO_COBRO: el cliente
        // puede seguir pidiendo rondas extra mientras el camarero cobra la cuenta
        // anterior; CobroServiceImpl ya suma todas las líneas de la comanda activa.
        // Solo el personal puede marcar una comanda como tomada sin conexión: desde la
        // carta pública (sin sesión) el flag se ignora y las raciones se respetan.
        boolean sinConexion = Boolean.TRUE.equals(request.getCreadaSinConexion()) && Sesion.actual().isPresent();
        // Un solo instante para todo el envío: cocina agrupa en un ticket lo que llegó a la vez.
        LocalDateTime fechaHora = sinConexion && request.getFechaHoraCliente() != null ? request.getFechaHoraCliente() : LocalDateTime.now();

        List<Comanda> activas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        boolean esNueva = activas.isEmpty();
        Comanda comanda = esNueva
                ? Comanda.builder().mesa(mesa).notas(request.getNotas()).fechaHora(fechaHora).build()
                : activas.get(activas.size() - 1);

        if (!esNueva && request.getNotas() != null && !request.getNotas().isBlank()) {
            comanda.setNotas(comanda.getNotas() == null || comanda.getNotas().isBlank()
                    ? request.getNotas()
                    : comanda.getNotas() + " | " + request.getNotas());
        }

        List<String> avisos = new ArrayList<>();
        List<LineaComanda> nuevas = new ArrayList<>();
        Envio envio = new Envio(avisos, sinConexion, fechaHora, false);
        for (CrearComandaRequest.LineaRequest lr : request.getLineas()) {
            nuevas.addAll(construirLineas(comanda, lr, envio));
        }
        // Sin conexión la comida ya salió: no hay nada que esperar.
        // En la barra se pide y se paga de una vez: nadie va a marchar los segundos.
        if (!Boolean.TRUE.equals(request.getMarcharTodo()) && !sinConexion && !mesa.esBarra())
            retenerCursosPosteriores(activas.stream().flatMap(c -> c.getLineas().stream()).toList(), nuevas);
        // Sin conexión ya lo decidió el TPV: lo que seguía esperando allí sigue esperando aquí.
        else if (sinConexion && request.getCursosEnEspera() != null)
            nuevas.stream().filter(l -> l.getCurso() != null && request.getCursosEnEspera().contains(l.getCurso()))
                    .forEach(l -> l.setRetenida(true));
        comanda.getLineas().addAll(nuevas);

        if (!esNueva) {
            comanda.setEstado(derivarEstado(comanda));
        }

        Comanda saved = comandaRepository.save(comanda);
        if (mesa.getEstado() == EstadoMesa.LIBRE) {
            mesa.setEstado(EstadoMesa.OCUPADA);
            mesaRepository.save(mesa);
            tiempoReal.mesa(mesa);
        }

        ComandaDto dto = toDto(saved);
        dto.setAvisos(avisos);
        tiempoReal.comanda(dto);
        log.info("{} #{} enviada a cocina — mesa {}", esNueva ? "Comanda" : "Sigue sobre comanda", saved.getId(), mesa.getNumero());
        return dto;
    }

    /**
     * Del envío sale ya el primer curso de cocina; los posteriores esperan a que la sala los marche.
     * Lo de un curso que ya esperaba en la comanda (un «sigue» de más segundos) espera con ello.
     * La barra no tiene curso y sale siempre.
     */
    private static void retenerCursosPosteriores(List<LineaComanda> existentes, List<LineaComanda> nuevas) {
        Curso primero = nuevas.stream().map(LineaComanda::getCurso).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        if (primero == null) return;
        Curso yaEsperando = existentes.stream().filter(l -> Boolean.TRUE.equals(l.getRetenida()))
                .map(LineaComanda::getCurso).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        for (LineaComanda l : nuevas) {
            if (l.getCurso() == null) continue;
            boolean posterior = l.getCurso().compareTo(primero) > 0;
            boolean esperaConOtros = yaEsperando != null && l.getCurso().compareTo(yaEsperando) >= 0;
            if (posterior || esperaConOtros) l.setRetenida(true);
        }
    }

    /** Lo que comparten las líneas de un envío. {@code simulado}: solo se comprueba y se calcula, sin gastar raciones. */
    private record Envio(List<String> avisos, boolean sinConexion, LocalDateTime fechaHora, boolean simulado) {}

    @Override
    @Transactional(readOnly = true)
    public List<LineaComandaDto> presupuestar(List<CrearComandaRequest.LineaRequest> lineas) {
        Comanda borrador = new Comanda();
        borrador.setLineas(new ArrayList<>());
        Envio envio = new Envio(new ArrayList<>(), false, LocalDateTime.now(), true);
        List<LineaComandaDto> vista = new ArrayList<>();
        for (CrearComandaRequest.LineaRequest lr : lineas) {
            List<LineaComanda> suyas = construirLineas(borrador, lr, envio);
            borrador.getLineas().addAll(suyas);
            // Una fila por línea pedida, aunque dentro sean varios menús iguales.
            LineaComandaDto dto = lineaToDto(suyas.getFirst());
            dto.setCantidad(lr.getCantidad());
            vista.add(dto);
        }
        return vista;
    }

    /** Una línea por plato o, en un menú del día, la que se cobra y las de sus platos, que van a cocina. */
    private List<LineaComanda> construirLineas(Comanda comanda, CrearComandaRequest.LineaRequest lr, Envio envio) {
        Plato plato = platoRepository.findById(lr.getPlatoId())
                .orElseThrow(() -> new EntityNotFoundException("Plato no encontrado: " + lr.getPlatoId()));
        // Lo comprueba también el servidor: un TPV sin actualizar no sabe que no se vende suelto.
        if (plato.getSoloMenu() && !envio.sinConexion())
            throw new RestauranteException("'" + plato.getNombre() + "' solo se sirve dentro del menú del día.");
        if (plato.getCategoria() != CategoriaPlato.MENU)
            return List.of(construirLinea(comanda, plato, lr, envio));
        // Un menú por línea, aunque sean iguales: así se anula o se invita entero, con sus platos.
        List<LineaComanda> lineas = new ArrayList<>();
        for (int i = 0; i < lr.getCantidad(); i++) lineas.addAll(construirMenu(comanda, plato, lr, lr.getClave() == null ? null : lr.getClave() + "#" + (i + 1), envio));
        return lineas;
    }

    private List<LineaComanda> construirMenu(Comanda comanda, Plato menu, CrearComandaRequest.LineaRequest lr, String clave, Envio envio) {
        if (lr.getMenu() == null || lr.getMenu().isEmpty())
            throw new RestauranteException("Elige los platos de «" + menu.getNombre() + "».");
        Map<ParteMenu, Map<Long, MenuPlato>> elegibles = menus.eleccionesDe(menu.getId());
        String grupo = UUID.randomUUID().toString().substring(0, 8);
        BigDecimal precio = menu.getPrecio();
        Set<ParteMenu> partes = EnumSet.noneOf(ParteMenu.class);
        List<LineaComanda> platos = new ArrayList<>();
        for (CrearComandaRequest.EleccionMenu e : lr.getMenu()) {
            if (!partes.add(e.getParte()))
                throw new RestauranteException("En «" + menu.getNombre() + "» se elige un solo plato de cada parte.");
            MenuPlato elegido = elegibles.getOrDefault(e.getParte(), Map.of()).get(e.getPlatoId());
            if (elegido == null) throw new RestauranteException("Ese plato no está en «" + menu.getNombre() + "».");
            CrearComandaRequest.LineaRequest suya = new CrearComandaRequest.LineaRequest();
            suya.setClave(clave == null ? null : clave + "." + e.getParte());
            suya.setPlatoId(e.getPlatoId());
            suya.setCantidad(1);
            suya.setCurso(e.getParte().curso());
            suya.setObservaciones(e.getObservaciones());
            suya.setOpcionIds(e.getOpcionIds());
            suya.setAlergias(e.getAlergias());
            LineaComanda linea = construirLinea(comanda, elegido.getPlato(), suya, envio);
            precio = precio.add(elegido.getSuplemento()).add(suplementos(linea.getOpciones()));
            linea.setPrecioUnitario(BigDecimal.ZERO);
            linea.setMenuGrupo(grupo);
            platos.add(linea);
        }
        CrearComandaRequest.LineaRequest cobro = new CrearComandaRequest.LineaRequest();
        cobro.setClave(clave);
        cobro.setPlatoId(menu.getId());
        cobro.setCantidad(1);
        cobro.setObservaciones(lr.getObservaciones());
        LineaComanda lineaMenu = construirLinea(comanda, menu, cobro, envio);
        lineaMenu.setPrecioUnitario(precio);
        lineaMenu.setMenuGrupo(grupo);
        // Cocina no la ve: nace servida y sin nada que descontar del inventario.
        lineaMenu.setCurso(null);
        lineaMenu.setEstado(EstadoLinea.LISTA);
        lineaMenu.setEntregada(true);
        lineaMenu.setStockDescontado(true);
        List<LineaComanda> lineas = new ArrayList<>(List.of(lineaMenu));
        lineas.addAll(platos);
        return lineas;
    }

    private static BigDecimal suplementos(List<OpcionElegida> opciones) {
        return opciones.stream().map(OpcionElegida::suplemento).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Con {@code sinConexion} la comida ya se sirvió: no se rechaza un plato agotado ni
     * se recortan las cantidades; las raciones quedan a 0 y se avisa de la sobreventa.
     */
    private LineaComanda construirLinea(Comanda comanda, Plato plato, CrearComandaRequest.LineaRequest lr, Envio envio) {
        if (!plato.getDisponible() && !envio.sinConexion())
            throw new RestauranteException("El plato '" + plato.getNombre() + "' no está disponible.");

        TamanoRacion tamano = lr.getTamano() != null ? lr.getTamano() : TamanoRacion.ENTERA;
        if (tamano == TamanoRacion.MEDIA && !Boolean.TRUE.equals(plato.getPermiteMediaRacion()))
            throw new RestauranteException("El plato '" + plato.getNombre() + "' no admite media ración.");

        BigDecimal multiplicador = tamano == TamanoRacion.MEDIA ? new BigDecimal("0.5") : BigDecimal.ONE;
        int cantidadFinal = lr.getCantidad();

        if (plato.getRacionesDisponibles() != null) {
            BigDecimal restante = plato.getRacionesDisponibles();
            BigDecimal solicitado = multiplicador.multiply(BigDecimal.valueOf(lr.getCantidad()));

            if (solicitado.compareTo(restante) > 0 && envio.sinConexion()) {
                envio.avisos().add("Vendidas sin conexión más raciones de '" + plato.getNombre()
                        + "' de las que quedaban (" + restante.stripTrailingZeros().toPlainString() + ").");
            } else if (solicitado.compareTo(restante) > 0) {
                if (envio.simulado())
                    throw new RestauranteException("De '" + plato.getNombre() + "' solo quedan " + restante.stripTrailingZeros().toPlainString() + " raciones.");
                cantidadFinal = restante.divide(multiplicador, 0, RoundingMode.FLOOR).intValue();
                if (cantidadFinal <= 0)
                    throw new RestauranteException("El plato '" + plato.getNombre() + "' no está disponible.");
                envio.avisos().add("Solo quedaban " + restante.stripTrailingZeros().toPlainString() + " raciones de '" + plato.getNombre() + "', se han ajustado.");
            }

            if (!envio.simulado()) {
                BigDecimal descuento = multiplicador.multiply(BigDecimal.valueOf(cantidadFinal));
                BigDecimal nuevoRestante = restante.subtract(descuento).max(BigDecimal.ZERO);
                plato.setRacionesDisponibles(nuevoRestante);
                if (nuevoRestante.compareTo(BigDecimal.ZERO) <= 0) {
                    plato.setDisponible(false);
                }
                platoRepository.save(plato);
                tiempoReal.plato(plato);
            }
        }

        // Un menú no lleva extras propios: van en cada uno de sus platos.
        List<OpcionElegida> elegidas = plato.getCategoria() == CategoriaPlato.MENU ? List.of()
                : opciones.elegir(plato, lr.getOpcionIds(), envio.sinConexion(), envio.avisos());
        BigDecimal precioUnitario = (tamano == TamanoRacion.MEDIA ? plato.getPrecioMediaRacion() : plato.getPrecio())
                .add(suplementos(elegidas));
        Curso curso = responsableDe(plato) == Responsable.BARRA ? null
                : lr.getCurso() != null ? lr.getCurso() : Curso.de(plato.getCategoria()).orElse(Curso.PRIMERO);

        return LineaComanda.builder()
                .comanda(comanda).clave(lr.getClave()).plato(plato).cantidad(cantidadFinal).tamano(tamano)
                .precioUnitario(precioUnitario).observaciones(lr.getObservaciones())
                .opciones(new ArrayList<>(elegidas)).alergias(lr.getAlergias() == null ? new HashSet<>() : new HashSet<>(lr.getAlergias()))
                .estado(EstadoLinea.PENDIENTE).fechaHora(envio.fechaHora()).curso(curso).build();
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstadoLinea(Long comandaId, Long lineaId, EstadoLinea nuevoEstado) {
        return cambiarEstadoLineas(comandaId, new CambiarEstadoLineasRequest(List.of(lineaId), nuevoEstado));
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstadoLineas(Long comandaId, CambiarEstadoLineasRequest request) {
        Comanda comanda = buscar(comandaId);
        Map<Long, LineaComanda> porId = comanda.getLineas().stream()
                .collect(Collectors.toMap(LineaComanda::getId, Function.identity()));
        List<LineaComanda> lineas = request.lineaIds().stream().distinct()
                .map(id -> Optional.ofNullable(porId.get(id))
                        .orElseThrow(() -> new EntityNotFoundException("Línea no encontrada: " + id)))
                .toList();
        lineas.forEach(l -> validarTransicion(l, request.estado()));
        lineas.forEach(l -> l.setEstado(request.estado()));
        return guardarYPublicar(comanda);
    }

    /** Cocina solo avanza; lo único que vuelve atrás es recuperar lo despachado y aún no servido. */
    private static void validarTransicion(LineaComanda l, EstadoLinea destino) {
        String plato = l.getPlato().getNombre();
        if (Boolean.TRUE.equals(l.getRetenida()))
            throw new RestauranteException("'" + plato + "' está en espera: la sala aún no lo ha marchado.");
        EstadoLinea origen = l.getEstado();
        if (origen == destino) return;
        if (origen == EstadoLinea.LISTA && Boolean.TRUE.equals(l.getEntregada()))
            throw new RestauranteException("'" + plato + "' ya está servido.");
        boolean valida = switch (destino) {
            case EN_PREPARACION -> origen == EstadoLinea.PENDIENTE || origen == EstadoLinea.LISTA;
            case LISTA -> true;
            case PENDIENTE -> false;
        };
        if (!valida)
            throw new RestauranteException("'" + plato + "' no puede volver a pendiente.");
    }

    @Override
    @Transactional
    public ComandaDto marchar(Long comandaId, Curso curso) {
        Comanda comanda = buscar(comandaId);
        mesaRepository.bloquear(comanda.getMesa().getId());
        List<LineaComanda> salen = comanda.getLineas().stream()
                .filter(l -> Boolean.TRUE.equals(l.getRetenida()) && l.getCurso() != null
                        && l.getCurso().compareTo(curso) <= 0)
                .toList();
        if (salen.isEmpty())
            throw new RestauranteException("No hay nada en espera para marchar en la mesa " + comanda.getMesa().getNumero() + ".");
        LocalDateTime ahora = LocalDateTime.now();
        salen.forEach(l -> { l.setRetenida(false); l.setHoraMarcha(ahora); });
        log.info("Marcha {} en la mesa {}", curso, comanda.getMesa().getNumero());
        return guardarYPublicar(comanda);
    }

    // Leyendo siempre lo último: varios equipos suben a la vez lo de la misma mesa y hay que ver lo del que entró antes.
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ComandaDto> avanzar(AvancesRequest request) {
        request.cambios().stream().flatMap(c -> lineaComandaRepository.mesaDe(c.clave(), c.lineaId()).stream())
                .collect(Collectors.toCollection(TreeSet::new)).forEach(mesaRepository::bloquear);
        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime hora = request.hora() == null || request.hora().isAfter(ahora) ? ahora : request.hora();
        Map<Long, ComandaDto> tocadas = new LinkedHashMap<>();
        for (AvanceLinea cambio : request.cambios()) {
            LineaComanda linea = lineaDe(cambio).orElse(null);
            if (linea == null) continue;
            Comanda comanda = linea.getComanda();
            if (Boolean.TRUE.equals(comanda.getPagada()) && !Boolean.TRUE.equals(comanda.getPorRecoger())) continue;
            if (cambio.accion() == AccionLinea.ANULAR) {
                int cantidad = Math.min(linea.getCantidad(), cambio.cantidad() == null ? linea.getCantidad() : cambio.cantidad());
                anularLinea(comanda.getId(), linea.getId(), new AnularLineaRequest(cantidad, cambio.motivo()))
                        .ifPresentOrElse(dto -> tocadas.put(comanda.getId(), dto), () -> tocadas.remove(comanda.getId()));
            } else if (aplicar(linea, cambio.accion(), hora)) {
                tocadas.put(comanda.getId(), null); // se guarda y se avisa una vez, al final
            }
        }
        tocadas.replaceAll((id, dto) -> dto != null ? dto : guardarYPublicar(buscar(id)));
        return List.copyOf(tocadas.values());
    }

    private Optional<LineaComanda> lineaDe(AvanceLinea cambio) {
        Optional<LineaComanda> porClave = cambio.clave() == null ? Optional.empty()
                : lineaComandaRepository.findByClave(cambio.clave()).stream().findFirst();
        return porClave.isPresent() || cambio.lineaId() == null ? porClave : lineaComandaRepository.findById(cambio.lineaId());
    }

    /** Si cambia algo. Lo que cocina empieza o termina es que ya había marchado, aunque ese aviso no haya llegado. */
    private static boolean aplicar(LineaComanda l, AccionLinea accion, LocalDateTime hora) {
        boolean entregada = Boolean.TRUE.equals(l.getEntregada());
        boolean cambia = switch (accion) {
            case MARCHAR -> Boolean.TRUE.equals(l.getRetenida());
            case EMPEZAR -> l.getEstado() == EstadoLinea.PENDIENTE;
            case LISTA -> l.getEstado() != EstadoLinea.LISTA;
            case RECUPERAR -> l.getEstado() == EstadoLinea.LISTA && !entregada;
            case SERVIR -> l.getEstado() == EstadoLinea.LISTA && !entregada;
            case ANULAR -> false;
        };
        if (!cambia) return false;
        if (Boolean.TRUE.equals(l.getRetenida())) {
            l.setRetenida(false);
            l.setHoraMarcha(hora);
        }
        switch (accion) {
            case EMPEZAR, RECUPERAR -> l.setEstado(EstadoLinea.EN_PREPARACION);
            case LISTA -> l.setEstado(EstadoLinea.LISTA);
            case SERVIR -> l.setEntregada(true);
            default -> { }
        }
        return true;
    }

    private Comanda buscar(Long comandaId) {
        return comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
    }

    /** Recalcula el estado, descuenta el inventario de lo recién despachado y avisa una sola vez. */
    private ComandaDto guardarYPublicar(Comanda comanda) {
        comanda.setEstado(derivarEstado(comanda));
        if (comanda.getLineas().stream().allMatch(l -> Boolean.TRUE.equals(l.getEntregada()))) {
            comanda.setEstado(EstadoComanda.ENTREGADO);
            comanda.setPorRecoger(false);
        }
        descontarStock(comanda.getLineas().stream().filter(l -> l.getEstado() == EstadoLinea.LISTA).toList());
        ComandaDto dto = toDto(comandaRepository.save(comanda));
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override
    @Transactional
    public Optional<ComandaDto> anularLinea(Long comandaId, Long lineaId, AnularLineaRequest request) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        LineaComanda linea = comanda.getLineas().stream()
                .filter(l -> l.getId().equals(lineaId)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Línea no encontrada: " + lineaId));
        if (Boolean.TRUE.equals(comanda.getPagada()))
            throw new RestauranteException("La comanda ya está cobrada");
        if (linea.esDeMenu())
            throw new RestauranteException("'" + linea.getPlato().getNombre() + "' va dentro de un menú: anula el menú entero.");
        List<LineaComanda> platosDelMenu = !linea.esMenu() ? List.of() : comanda.getLineas().stream()
                .filter(l -> l.esDeMenu() && linea.getMenuGrupo().equals(l.getMenuGrupo())).toList();
        boolean empezada = linea.esMenu()
                ? platosDelMenu.stream().anyMatch(l -> l.getEstado() != EstadoLinea.PENDIENTE)
                : linea.getEstado() != EstadoLinea.PENDIENTE;

        Sesion autor = Sesion.actual().orElse(null);
        String motivo = request.motivo() == null || request.motivo().isBlank() ? null : request.motivo().trim();
        if (empezada) {
            boolean puede = autor != null && (autor.tipo() == TipoToken.ADMIN || autor.rol() == RolEmpleado.ENCARGADO);
            if (!puede)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cocina ya ha empezado este plato: solo un encargado puede anularlo");
            if (motivo == null)
                throw new RestauranteException("Indica el motivo: cocina ya ha empezado este plato");
        }

        int cobradas = pagoLineaRepository.findByLineaIdIn(List.of(lineaId)).stream().mapToInt(PagoLinea::getCantidad).sum();
        int anulables = linea.getCantidad() - cobradas;
        if (request.cantidad() > anulables)
            throw new RestauranteException(anulables <= 0
                    ? "Ese plato ya está cobrado"
                    : "Solo se pueden anular " + anulables + " unidades sin cobrar");

        Mesa mesa = comanda.getMesa();
        mesaRepository.bloquear(mesa.getId()); // misma entidad gestionada; solo se toma el bloqueo
        BigDecimal importeAnulado = linea.getPrecioUnitario().multiply(BigDecimal.valueOf(request.cantidad()));
        Optional<Ticket> ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId());
        exigirQueCubraLoCobrado(ticket, mesa, importeAnulado);

        bloquearContados(Stream.concat(Stream.of(linea), platosDelMenu.stream()).map(l -> l.getPlato().getId()));
        lineaAnuladaRepository.save(LineaAnulada.builder()
                .mesaNumero(mesa.getNumero()).comandaId(comandaId)
                .platoId(linea.getPlato().getId()).platoNombre(linea.getPlato().getNombre())
                .tamano(linea.getTamano()).cantidad(request.cantidad()).precioUnitario(linea.getPrecioUnitario())
                .estadoPrevio(linea.getEstado()).motivo(motivo)
                .empleadoId(autor == null ? null : autor.empleadoId())
                .empleadoNombre(autor == null || autor.empleadoNombre() == null ? "Administración" : autor.empleadoNombre())
                .build());
        devolverRaciones(linea.getPlato(), linea.getTamano(), request.cantidad());

        linea.setCantidad(linea.getCantidad() - request.cantidad());
        if (linea.getCantidad() == 0) {
            platosDelMenu.forEach(l -> devolverRaciones(l.getPlato(), l.getTamano(), l.getCantidad()));
            comanda.getLineas().removeAll(platosDelMenu);
            comanda.getLineas().remove(linea);
        }
        log.info("Anuladas {} x '{}' en la mesa {}", request.cantidad(), linea.getPlato().getNombre(), mesa.getNumero());

        if (comanda.getLineas().isEmpty()) {
            mesa.getComandas().remove(comanda);
            comandaRepository.delete(comanda);
            ComandaDto vacia = toDto(comanda);
            tiempoReal.comanda(vacia);
            liberarSiVacia(mesa, ticket);
            return Optional.empty();
        }
        comanda.setEstado(derivarEstado(comanda));
        ComandaDto dto = toDto(comandaRepository.save(comanda));
        tiempoReal.comanda(dto);
        return Optional.of(dto);
    }

    /** No se puede dejar la cuenta por debajo de lo que ya se ha cobrado a cuenta. */
    private void exigirQueCubraLoCobrado(Optional<Ticket> ticket, Mesa mesa, BigDecimal importeAnulado) {
        if (ticket.isEmpty() || ticket.get().getPagadoHastaAhora() == null
                || ticket.get().getPagadoHastaAhora().signum() <= 0) return;
        BigDecimal total = comandaRepository.findComandasActivasPorMesa(mesa.getId()).stream()
                .flatMap(c -> c.getLineas().stream())
                .map(l -> l.getPrecioUnitario().multiply(BigDecimal.valueOf(l.getCantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .subtract(importeAnulado);
        if (total.compareTo(ticket.get().getPagadoHastaAhora()) < 0)
            throw new RestauranteException("La cuenta quedaría por debajo de lo ya cobrado (" + ticket.get().getPagadoHastaAhora() + " €)");
    }

    /**
     * Coge turno en los platos que llevan la cuenta de las raciones y relee cuántas quedan de verdad. Sin esto, dos TPV
     * que tocan el mismo plato a la vez restan de la misma cifra, o MySQL corta a uno con un «Deadlock». Siempre de
     * menor a mayor id: así dos pedidos con los mismos platos en otro orden no se esperan el uno al otro.
     */
    private void bloquearContados(Stream<Long> platoIds) {
        em.flush(); // releer descarta lo que esta misma operación hubiera cambiado sin guardar
        platoIds.distinct().sorted().forEach(id -> platoRepository.findById(id).filter(p -> p.getRacionesDisponibles() != null)
                .ifPresent(p -> em.refresh(p, LockModeType.PESSIMISTIC_WRITE)));
    }

    private void devolverRaciones(Plato plato, TamanoRacion tamano, int cantidad) {
        if (plato.getRacionesDisponibles() == null) return;
        BigDecimal multiplicador = tamano == TamanoRacion.MEDIA ? new BigDecimal("0.5") : BigDecimal.ONE;
        plato.setRacionesDisponibles(plato.getRacionesDisponibles().add(multiplicador.multiply(BigDecimal.valueOf(cantidad))));
        plato.setDisponible(true);
        platoRepository.save(plato);
        tiempoReal.plato(plato);
    }

    /** Sin nada pendiente, la mesa vuelve a estar libre y su ticket (sin cobros, ya comprobado) sobra. */
    private void liberarSiVacia(Mesa mesa, Optional<Ticket> ticket) {
        if (!comandaRepository.findComandasActivasPorMesa(mesa.getId()).isEmpty()) return;
        ticket.ifPresent(ticketRepository::delete);
        mesa.setEstado(EstadoMesa.LIBRE);
        mesaRepository.save(mesa);
        tiempoReal.mesa(mesa);
    }

    /** Cada línea descuenta una sola vez, aunque se recupere y se vuelva a despachar. */
    private void descontarStock(List<LineaComanda> lineas) {
        List<LineaComanda> pendientes = lineas.stream().filter(l -> !Boolean.TRUE.equals(l.getStockDescontado())).toList();
        if (pendientes.isEmpty()) return;
        if (moduloInventario.habilitado()) inventarioService.descontarStock(pendientes);
        pendientes.forEach(l -> l.setStockDescontado(true));
    }

    private EstadoComanda derivarEstado(Comanda comanda) {
        // La línea de un menú nace lista; lo que cuenta es cómo van sus platos.
        List<LineaComanda> lineas = comanda.getLineas().stream().filter(l -> !l.esMenu()).toList();
        boolean todasListas  = lineas.stream().allMatch(l -> l.getEstado() == EstadoLinea.LISTA);
        if (todasListas) return EstadoComanda.LISTA;
        boolean algunaActiva = lineas.stream().anyMatch(l ->
                l.getEstado() == EstadoLinea.EN_PREPARACION || l.getEstado() == EstadoLinea.LISTA);
        if (algunaActiva) return EstadoComanda.EN_PREPARACION;
        return EstadoComanda.PENDIENTE;
    }

    @Override
    @Transactional
    public ComandaDto marcarPagada(Long comandaId, boolean sigueEnCocina) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        if (sigueEnCocina) {
            // La mesa queda libre y ya nadie va a marchar lo que esperaba: sale ahora.
            LocalDateTime ahora = LocalDateTime.now();
            comanda.getLineas().stream().filter(l -> Boolean.TRUE.equals(l.getRetenida())).forEach(l -> { l.setRetenida(false); l.setHoraMarcha(ahora); });
        }
        // Lo cobrado se ha gastado, aunque en cocina nadie haya pulsado «Listo» (o trabajen solo con papel).
        descontarStock(comanda.getLineas());
        boolean queda = sigueEnCocina && comanda.getLineas().stream().anyMatch(l -> !Boolean.TRUE.equals(l.getEntregada()));
        comanda.setPorRecoger(queda);
        comanda.setEstado(queda ? derivarEstado(comanda) : EstadoComanda.ENTREGADO);
        comanda.setPagada(true);
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override
    @Transactional
    public void cerrarVentaRapida(Long comandaId, boolean yaServida) {
        Comanda comanda = buscar(comandaId);
        List<LineaComanda> servidas = comanda.getLineas().stream()
                .filter(l -> yaServida || responsableDe(l) == Responsable.BARRA).toList();
        servidas.forEach(l -> { l.setEstado(EstadoLinea.LISTA); l.setEntregada(true); l.setRetenida(false); });
        descontarStock(comanda.getLineas());
        comanda.setPagada(true);
        boolean quedaCocina = comanda.getLineas().stream().anyMatch(l -> !Boolean.TRUE.equals(l.getEntregada()));
        comanda.setPorRecoger(quedaCocina);
        comanda.setEstado(quedaCocina ? derivarEstado(comanda) : EstadoComanda.ENTREGADO);
        tiempoReal.comanda(toDto(comandaRepository.save(comanda)));
    }

    @Override
    @Transactional
    public ComandaDto entregarLineasResponsable(Long comandaId, Responsable responsable) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        // Solo se sirve lo que está listo: lo que aún se prepara o espera sigue en cocina.
        List<LineaComanda> servidas = comanda.getLineas().stream()
                .filter(l -> responsableDe(l) == responsable && l.getEstado() == EstadoLinea.LISTA
                        && !Boolean.TRUE.equals(l.getEntregada()))
                .toList();
        if (servidas.isEmpty())
            throw new RestauranteException("No hay nada listo de " + (responsable == Responsable.BARRA ? "barra" : "cocina")
                    + " en la mesa " + comanda.getMesa().getNumero() + ".");
        servidas.forEach(l -> l.setEntregada(true));

        if (comanda.getLineas().stream().allMatch(LineaComanda::getEntregada)) {
            comanda.setEstado(EstadoComanda.ENTREGADO);
            comanda.setPorRecoger(false);
        }

        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstado(Long comandaId, EstadoComanda nuevoEstado) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        comanda.setEstado(nuevoEstado);
        if (nuevoEstado == EstadoComanda.LISTA) descontarStock(comanda.getLineas());
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override @Transactional(readOnly = true)
    public void publicar(Long comandaId) {
        tiempoReal.comanda(obtenerPorId(comandaId));
    }

    @Override @Transactional(readOnly = true)
    public void publicarMovida(Long comandaId, Long mesaOrigenId) {
        tiempoReal.comandaMovida(obtenerPorId(comandaId), mesaOrigenId);
    }

    @Override @Transactional(readOnly = true)
    public List<ComandaDto> obtenerComandasActivas() {
        return comandaRepository.findComandasActivas(LocalDateTime.now().minus(POR_RECOGER)).stream().map(this::toDto).toList();
    }
    @Override @Transactional(readOnly = true)
    public List<ComandaDto> obtenerPorMesa(Long mesaId) {
        return comandaRepository.findComandasActivasPorMesa(mesaId).stream().map(this::toDto).toList();
    }
    @Override @Transactional(readOnly = true)
    public ComandaDto obtenerPorId(Long id) {
        return toDto(comandaRepository.findByIdWithLineas(id)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + id)));
    }

    private ComandaDto toDto(Comanda c) {
        ComandaDto dto = new ComandaDto();
        dto.setId(c.getId());
        dto.setMesaId(c.getMesa().getId());
        dto.setMesaNumero(c.getMesa().getNumero());
        dto.setFechaHora(c.getFechaHora());
        dto.setEstado(c.getEstado());
        dto.setPagada(c.getPagada());
        dto.setPorRecoger(c.getPorRecoger());
        dto.setNotas(c.getNotas());
        dto.setLineas(c.getLineas() == null ? List.of() :
                c.getLineas().stream().map(this::lineaToDto).toList());
        return dto;
    }

    private LineaComandaDto lineaToDto(LineaComanda l) {
        LineaComandaDto dto = new LineaComandaDto();
        dto.setId(l.getId());
        dto.setClave(l.getClave());
        dto.setPlatoId(l.getPlato().getId());
        dto.setPlatoNombre(l.getPlato().getNombre());
        dto.setCantidad(l.getCantidad());
        dto.setTamano(l.getTamano());
        dto.setPrecioUnitario(l.getPrecioUnitario());
        dto.setPrecioCarta(l.getPrecioCarta());
        dto.setDescuentoPorc(l.getDescuentoPorc());
        dto.setMotivoDescuento(l.getMotivoDescuento());
        dto.setObservaciones(l.getObservaciones());
        dto.setDetalle(l.detalle());
        dto.setAlergias(Set.copyOf(l.getAlergias()));
        dto.setMenuGrupo(l.getMenuGrupo());
        dto.setDeMenu(l.esDeMenu());
        dto.setEstado(l.getEstado());
        dto.setFechaHora(l.getFechaHora());
        dto.setEntregada(l.getEntregada());
        dto.setResponsable(responsableDe(l));
        dto.setCurso(l.getCurso());
        dto.setRetenida(l.getRetenida());
        dto.setHoraMarcha(l.getHoraMarcha() != null || Boolean.TRUE.equals(l.getRetenida()) ? l.getHoraMarcha() : l.getFechaHora());
        return dto;
    }

    /** Hereda el responsable del plato para que el frontend pueda filtrar. */
    private static Responsable responsableDe(LineaComanda l) {
        return responsableDe(l.getPlato());
    }

    private static Responsable responsableDe(Plato p) {
        return p.getResponsable() != null ? p.getResponsable() : Responsable.COCINA;
    }
}
