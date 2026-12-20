package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.dto.LineaComandaDto;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.InventarioService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.repository.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ComandaServiceImpl implements ComandaService {

    private final ComandaRepository      comandaRepository;
    private final MesaRepository         mesaRepository;
    private final PlatoRepository        platoRepository;
    private final LineaComandaRepository lineaComandaRepository;
    private final InventarioService      inventarioService;
    // El inventario es un módulo por restaurante: solo se descuenta stock si lo tiene activo.
    private final ModuloInventarioGuard  moduloInventario;
    private final TiempoRealPublisher    tiempoReal;

    @Override
    @Transactional
    public ComandaDto crearComanda(CrearComandaRequest request) {
        Mesa mesa = mesaRepository.findById(request.getMesaId())
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + request.getMesaId()));

        // Una mesa solo tiene una comanda activa a la vez: si ya existe, el pedido
        // es un "sigue" y sus líneas se añaden a esa comanda en vez de crear una
        // fila nueva. No se bloquea si la mesa está ESPERANDO_COBRO: el cliente
        // puede seguir pidiendo rondas extra mientras el camarero cobra la cuenta
        // anterior; CobroServiceImpl ya suma todas las líneas de la comanda activa.
        // Solo el personal puede marcar una comanda como tomada sin conexión: desde la
        // carta pública (sin sesión) el flag se ignora y las raciones se respetan.
        boolean sinConexion = Boolean.TRUE.equals(request.getCreadaSinConexion()) && Sesion.actual().isPresent();
        LocalDateTime fechaHora = sinConexion && request.getFechaHoraCliente() != null ? request.getFechaHoraCliente() : null;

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
        for (CrearComandaRequest.LineaRequest lr : request.getLineas()) {
            comanda.getLineas().add(construirLinea(comanda, lr, avisos, sinConexion, fechaHora));
        }

        if (!esNueva) {
            comanda.setEstado(derivarEstado(comanda));
        }

        Comanda saved = comandaRepository.save(comanda);
        if (mesa.getEstado() == EstadoMesa.LIBRE) {
            mesa.setEstado(EstadoMesa.OCUPADA);
            mesaRepository.save(mesa);
        }

        ComandaDto dto = toDto(saved);
        dto.setAvisos(avisos);
        tiempoReal.comanda(dto);
        log.info("{} #{} enviada a cocina — mesa {}", esNueva ? "Comanda" : "Sigue sobre comanda", saved.getId(), mesa.getNumero());
        return dto;
    }

    /**
     * Con {@code sinConexion} la comida ya se sirvió: no se rechaza un plato agotado ni
     * se recortan las cantidades; las raciones quedan a 0 y se avisa de la sobreventa.
     */
    private LineaComanda construirLinea(Comanda comanda, CrearComandaRequest.LineaRequest lr, List<String> avisos,
                                        boolean sinConexion, LocalDateTime fechaHora) {
        Plato plato = platoRepository.findById(lr.getPlatoId())
                .orElseThrow(() -> new EntityNotFoundException("Plato no encontrado: " + lr.getPlatoId()));
        if (!plato.getDisponible() && !sinConexion)
            throw new RestauranteException("El plato '" + plato.getNombre() + "' no está disponible.");

        TamanoRacion tamano = lr.getTamano() != null ? lr.getTamano() : TamanoRacion.ENTERA;
        if (tamano == TamanoRacion.MEDIA && !Boolean.TRUE.equals(plato.getPermiteMediaRacion()))
            throw new RestauranteException("El plato '" + plato.getNombre() + "' no admite media ración.");

        BigDecimal multiplicador = tamano == TamanoRacion.MEDIA ? new BigDecimal("0.5") : BigDecimal.ONE;
        int cantidadFinal = lr.getCantidad();

        if (plato.getRacionesDisponibles() != null) {
            BigDecimal restante = plato.getRacionesDisponibles();
            BigDecimal solicitado = multiplicador.multiply(BigDecimal.valueOf(lr.getCantidad()));

            if (solicitado.compareTo(restante) > 0 && sinConexion) {
                avisos.add("Vendidas sin conexión más raciones de '" + plato.getNombre()
                        + "' de las que quedaban (" + restante + ").");
            } else if (solicitado.compareTo(restante) > 0) {
                cantidadFinal = restante.divide(multiplicador, 0, RoundingMode.FLOOR).intValue();
                if (cantidadFinal <= 0)
                    throw new RestauranteException("El plato '" + plato.getNombre() + "' no está disponible.");
                avisos.add("Solo quedaban " + restante + " raciones de '" + plato.getNombre() + "', se han ajustado.");
            }

            BigDecimal descuento = multiplicador.multiply(BigDecimal.valueOf(cantidadFinal));
            BigDecimal nuevoRestante = restante.subtract(descuento).max(BigDecimal.ZERO);
            plato.setRacionesDisponibles(nuevoRestante);
            if (nuevoRestante.compareTo(BigDecimal.ZERO) <= 0) {
                plato.setDisponible(false);
            }
            platoRepository.save(plato);
            tiempoReal.plato(plato);
        }

        BigDecimal precioUnitario = tamano == TamanoRacion.MEDIA ? plato.getPrecioMediaRacion() : plato.getPrecio();

        return LineaComanda.builder()
                .comanda(comanda).plato(plato).cantidad(cantidadFinal).tamano(tamano)
                .precioUnitario(precioUnitario).observaciones(lr.getObservaciones())
                .estado(EstadoLinea.PENDIENTE).fechaHora(fechaHora).build();
    }

    @Override
    @Transactional
    public ComandaDto cambiarEstadoLinea(Long comandaId, Long lineaId, EstadoLinea nuevoEstado) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        LineaComanda linea = comanda.getLineas().stream()
                .filter(l -> l.getId().equals(lineaId)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Línea no encontrada: " + lineaId));

        linea.setEstado(nuevoEstado);
        lineaComandaRepository.save(linea);

        EstadoComanda estadoAnterior = comanda.getEstado();
        EstadoComanda estadoNuevo   = derivarEstado(comanda);
        comanda.setEstado(estadoNuevo);
        Comanda saved = comandaRepository.save(comanda);

        if (estadoAnterior != EstadoComanda.LISTA && estadoNuevo == EstadoComanda.LISTA) {
            descontarStockSiProcede(comandaId);
            log.info("Comanda #{} completada", comandaId);
        }

        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    private void descontarStockSiProcede(Long comandaId) {
        if (moduloInventario.habilitado()) inventarioService.descontarStockPorComanda(comandaId);
    }

    private EstadoComanda derivarEstado(Comanda comanda) {
        List<LineaComanda> lineas = comanda.getLineas();
        boolean todasListas  = lineas.stream().allMatch(l -> l.getEstado() == EstadoLinea.LISTA);
        if (todasListas) return EstadoComanda.LISTA;
        boolean algunaActiva = lineas.stream().anyMatch(l ->
                l.getEstado() == EstadoLinea.EN_PREPARACION || l.getEstado() == EstadoLinea.LISTA);
        if (algunaActiva) return EstadoComanda.EN_PREPARACION;
        return EstadoComanda.PENDIENTE;
    }

    @Override
    @Transactional
    public ComandaDto marcarPagada(Long comandaId) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));
        comanda.setEstado(EstadoComanda.ENTREGADO);
        comanda.setPagada(true);
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override
    @Transactional
    public ComandaDto entregarLineasResponsable(Long comandaId, Responsable responsable) {
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        comanda.getLineas().stream()
                .filter(l -> responsableDe(l) == responsable)
                .forEach(l -> l.setEntregada(true));

        if (comanda.getLineas().stream().allMatch(LineaComanda::getEntregada)) {
            comanda.setEstado(EstadoComanda.ENTREGADO);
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
        EstadoComanda anterior = comanda.getEstado();
        comanda.setEstado(nuevoEstado);
        if (anterior != EstadoComanda.LISTA && nuevoEstado == EstadoComanda.LISTA)
            descontarStockSiProcede(comandaId);
        Comanda saved = comandaRepository.save(comanda);
        ComandaDto dto = toDto(saved);
        tiempoReal.comanda(dto);
        return dto;
    }

    @Override @Transactional(readOnly = true)
    public List<ComandaDto> obtenerComandasActivas() {
        return comandaRepository.findComandasActivas().stream().map(this::toDto).toList();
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
        dto.setNotas(c.getNotas());
        dto.setLineas(c.getLineas() == null ? List.of() :
                c.getLineas().stream().map(this::lineaToDto).toList());
        return dto;
    }

    private LineaComandaDto lineaToDto(LineaComanda l) {
        LineaComandaDto dto = new LineaComandaDto();
        dto.setId(l.getId());
        dto.setPlatoId(l.getPlato().getId());
        dto.setPlatoNombre(l.getPlato().getNombre());
        dto.setCantidad(l.getCantidad());
        dto.setTamano(l.getTamano());
        dto.setPrecioUnitario(l.getPrecioUnitario());
        dto.setObservaciones(l.getObservaciones());
        dto.setEstado(l.getEstado());
        dto.setFechaHora(l.getFechaHora());
        dto.setEntregada(l.getEntregada());
        dto.setResponsable(responsableDe(l));
        return dto;
    }

    /** Hereda el responsable del plato para que el frontend pueda filtrar. */
    private Responsable responsableDe(LineaComanda l) {
        return l.getPlato().getResponsable() != null ? l.getPlato().getResponsable() : Responsable.COCINA;
    }
}
