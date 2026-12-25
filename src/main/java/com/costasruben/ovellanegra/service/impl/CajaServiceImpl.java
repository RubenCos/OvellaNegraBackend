package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.tenant.DispositivosCaidos;
import com.costasruben.ovellanegra.enums.TipoDispositivo;
import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.CierreCaja;
import com.costasruben.ovellanegra.entities.MovimientoCaja;
import com.costasruben.ovellanegra.entities.Pago;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.TipoMovimiento;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.exception.MesasAbiertasException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.CajaService;
import com.costasruben.ovellanegra.service.Iva;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CajaServiceImpl implements CajaService {

    private static final String EFECTIVO = "EFECTIVO";
    private static final String TARJETA = "TARJETA";
    private static final String BIZUM = "BIZUM";
    private static final String ADMINISTRACION = "Administración";
    private static final BigDecimal IVA_POR_DEFECTO = new BigDecimal("10.00");

    /** Billetes y monedas de euro que se pueden contar en el recuento. */
    private static final List<BigDecimal> DENOMINACIONES = List.of(
            "500", "200", "100", "50", "20", "10", "5", "2", "1", "0.50", "0.20", "0.10", "0.05", "0.02", "0.01")
            .stream().map(BigDecimal::new).toList();

    private final PagoRepository pagoRepository;
    private final CierreCajaRepository cierreCajaRepository;
    private final MovimientoCajaRepository movimientoRepository;
    private final MesaRepository mesaRepository;
    private final LineaComandaRepository lineaComandaRepository;
    private final RestauranteRepository restauranteRepository;
    private final JsonMapper jsonMapper;
    private final DispositivoRepository dispositivos;
    private final DispositivosCaidos caidos;

    @Override
    @Transactional(readOnly = true)
    public InformeCajaDto obtenerInformeHoy() {
        InformeCajaDto informe = construirInforme(inicioPeriodoActual(), LocalDateTime.now());
        informe.setSinConexion(sinConexion(informe.getDesde()));
        return ciegoParaQuienPregunta() ? recortarParaArqueoCiego(informe) : informe;
    }

    /** Los otros TPV que se cayeron en este periodo y no han vuelto. Lo que hayan cobrado entrará en la próxima caja. */
    private List<DispositivoCaidoDto> sinConexion(LocalDateTime desde) {
        Map<Long, LocalDateTime> cuando = caidos.desde();
        if (cuando.isEmpty()) return List.of();
        Long este = Sesion.actual().map(Sesion::dispositivoId).orElse(null);
        return dispositivos.findAllByOrderByFechaAltaAsc().stream()
                .filter(d -> d.isActivo() && d.getTipo() == TipoDispositivo.TPV && !d.getId().equals(este))
                .filter(d -> cuando.containsKey(d.getId()) && (desde == null || cuando.get(d.getId()).isAfter(desde)))
                .map(d -> new DispositivoCaidoDto(d.getNombre(), d.getSerie(), cuando.get(d.getId()))).toList();
    }

    @Override
    @Transactional
    public MovimientoCajaDto registrarMovimiento(MovimientoCajaRequest request) {
        Sesion sesion = Sesion.actual().orElse(null);
        MovimientoCaja m = movimientoRepository.save(MovimientoCaja.builder()
                .tipo(request.tipo())
                .importe(request.importe().setScale(2, RoundingMode.HALF_UP))
                .concepto(request.concepto().trim())
                .empleadoId(sesion != null ? sesion.empleadoId() : null)
                .empleadoNombre(sesion != null && sesion.empleadoNombre() != null ? sesion.empleadoNombre() : ADMINISTRACION)
                .build());
        log.info("Movimiento de caja: {} {} ({})", m.getTipo(), m.getImporte(), m.getConcepto());
        return toDto(m);
    }

    @Override
    @Transactional
    public CierreCajaDto cerrarCaja(CerrarCajaRequest request) {
        // Bloquea el restaurante: dos cierres a la vez no cogen el mismo periodo ni el mismo número.
        restauranteRepository.bloquear(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));

        BigDecimal efectivoContado = efectivoContado(request);
        InformeCajaDto informe = construirInforme(inicioPeriodoActual(), LocalDateTime.now());

        int mesasAbiertas = informe.getMesasAbiertas().size();
        if (mesasAbiertas > 0 && !request.isForzar()) throw new MesasAbiertasException(informe.getMesasAbiertas());

        BigDecimal esperado = request.getFondoCaja().add(informe.getEfectivoNeto());
        BigDecimal descuadre = efectivoContado.subtract(esperado).setScale(2, RoundingMode.HALF_UP);
        String quien = Sesion.actual().map(Sesion::empleadoNombre).orElse(ADMINISTRACION);

        CierreCaja cierre = CierreCaja.builder()
                .numero(cierreCajaRepository.ultimoNumero() + 1)
                .fechaInicio(informe.getDesde())
                .fechaFin(informe.getHasta())
                .totalEfectivo(informe.getTotalEfectivo())
                .totalTarjeta(informe.getTotalTarjeta())
                .totalBizum(informe.getTotalBizum())
                .totalOtros(informe.getTotalOtros())
                .totalGeneral(informe.getTotalGeneral())
                .numPagos(informe.getNumPagos())
                .entradas(informe.getEntradas())
                .salidas(informe.getSalidas())
                .fondoCaja(request.getFondoCaja())
                .efectivoEsperado(esperado)
                .efectivoContado(efectivoContado)
                .descuadre(descuadre)
                // Si no lo escriben, firma quien cierra (encargado con su PIN).
                .responsable(request.getResponsable() != null && !request.getResponsable().isBlank()
                        ? request.getResponsable().trim() : quien)
                .notas(request.getNotas())
                .mesasAbiertas(mesasAbiertas)
                .forzadoPor(mesasAbiertas > 0 ? quien : null)
                .instantanea(jsonMapper.writeValueAsString(new Instantanea(informe, recuentoLimpio(request.getRecuento()))))
                .build();

        CierreCaja saved = cierreCajaRepository.save(cierre);
        log.info("Caja cerrada: Z {} periodo {} — {}, descuadre {}", saved.getNumero(),
                cierre.getFechaInicio(), cierre.getFechaFin(), descuadre);
        return toDto(saved, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CierreCajaDto> listarCierres() {
        return cierreCajaRepository.findAllByOrderByFechaFinDesc().stream().map(c -> toDto(c, false)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CierreCajaDto obtenerCierre(Long id) {
        return cierreCajaRepository.findById(id).map(c -> toDto(c, true))
                .orElseThrow(() -> new EntityNotFoundException("Cierre no encontrado"));
    }

    @Override
    @Transactional(readOnly = true)
    public CajaConfigDto obtenerConfig() {
        return new CajaConfigDto(restauranteActual().isArqueoCiego());
    }

    @Override
    @Transactional
    public CajaConfigDto guardarConfig(CajaConfigDto config) {
        Restaurante r = restauranteActual();
        r.setArqueoCiego(config.arqueoCiego());
        return new CajaConfigDto(r.isArqueoCiego());
    }

    /**
     * Punto de partida del periodo aún no cerrado: el fin del último cierre,
     * o el inicio del día de hoy si nunca se ha cerrado caja. Usado
     * idénticamente por el informe en vivo y por el cierre, para que cerrar
     * caja reconcilie exactamente lo que el informe en vivo mostró (sin doble
     * conteo si el negocio cierra pasada la medianoche).
     */
    private LocalDateTime inicioPeriodoActual() {
        return cierreCajaRepository.findTopByOrderByFechaFinDesc()
                .map(CierreCaja::getFechaFin)
                .orElseGet(() -> LocalDate.now().atStartOfDay());
    }

    private InformeCajaDto construirInforme(LocalDateTime desde, LocalDateTime hasta) {
        List<Pago> pagos = pagoRepository.findByFechaBetweenConTicketYMesa(desde, hasta);
        List<MovimientoCaja> movimientos = movimientoRepository.findByFechaBetweenOrderByFechaAsc(desde, hasta);

        BigDecimal totalEfectivo = sumaPorMetodo(pagos, EFECTIVO);
        BigDecimal totalTarjeta = sumaPorMetodo(pagos, TARJETA);
        BigDecimal totalBizum = sumaPorMetodo(pagos, BIZUM);
        BigDecimal totalGeneral = suma(pagos.stream().map(Pago::getImporte).toList());
        BigDecimal totalOtros = totalGeneral
                .subtract(totalEfectivo).subtract(totalTarjeta).subtract(totalBizum);
        BigDecimal entradas = sumaMovimientos(movimientos, TipoMovimiento.ENTRADA);
        BigDecimal salidas = sumaMovimientos(movimientos, TipoMovimiento.SALIDA);

        InformeCajaDto dto = new InformeCajaDto();
        Restaurante r = restauranteActual();
        dto.setRestaurante(r.getNombre());
        dto.setRazonSocial(r.getRazonSocial());
        dto.setNif(r.getNif());
        dto.setDesde(desde);
        dto.setHasta(hasta);
        dto.setPagos(pagos.stream().map(this::toPagoLogDto).toList());
        dto.setTotalEfectivo(totalEfectivo);
        dto.setTotalTarjeta(totalTarjeta);
        dto.setTotalBizum(totalBizum);
        dto.setTotalOtros(totalOtros);
        dto.setTotalGeneral(totalGeneral);
        dto.setNumPagos(cobros(pagos));
        dto.setMovimientos(movimientos.stream().map(this::toDto).toList());
        dto.setEntradas(entradas);
        dto.setSalidas(salidas);
        dto.setEfectivoNeto(totalEfectivo.add(entradas).subtract(salidas));
        dto.setDescuentos(lineaComandaRepository.sumaDescuentos(desde, hasta));
        dto.setIvas(desgloseIva(pagos));
        dto.setPorEmpleado(ventasPorEmpleado(pagos));
        dto.setMesasAbiertas(mesaRepository.findAbiertas(EstadoMesa.LIBRE).stream()
                .map(m -> new MesaAbiertaDto(m.getNumero(), m.getZona() != null ? m.getZona().getNombre() : null, m.getEstado()))
                .toList());
        dto.setProximoZ(cierreCajaRepository.ultimoNumero() + 1);
        return dto;
    }

    /**
     * IVA por tipo. Se agrupa primero y se desglosa sobre el total del grupo
     * (base = total / (1 + tipo)): redondear pago a pago acumularía céntimos de error.
     */
    private List<IvaDto> desgloseIva(List<Pago> pagos) {
        Map<BigDecimal, BigDecimal> porTipo = new TreeMap<>();
        for (Pago p : pagos) {
            BigDecimal tipo = p.getTicket().getIvaPorc() != null ? p.getTicket().getIvaPorc() : IVA_POR_DEFECTO;
            porTipo.merge(tipo.setScale(2, RoundingMode.HALF_UP), p.getImporte(), BigDecimal::add);
        }
        return porTipo.entrySet().stream().map(e -> {
            BigDecimal total = e.getValue().setScale(2, RoundingMode.HALF_UP);
            BigDecimal base = Iva.base(total, e.getKey());
            return new IvaDto(e.getKey(), base, total.subtract(base), total);
        }).toList();
    }

    /** Cuántos cobros hay: el dinero que se devuelve va en negativo y no cuenta como uno. */
    private static int cobros(List<Pago> pagos) {
        return (int) pagos.stream().filter(p -> p.getImporte().signum() > 0).count();
    }

    private List<VentasEmpleadoDto> ventasPorEmpleado(List<Pago> pagos) {
        Map<String, List<Pago>> porEmpleado = pagos.stream().collect(Collectors.groupingBy(
                p -> p.getEmpleadoNombre() != null ? p.getEmpleadoNombre() : ADMINISTRACION, TreeMap::new, Collectors.toList()));
        return porEmpleado.entrySet().stream()
                .map(e -> new VentasEmpleadoDto(e.getKey(), cobros(e.getValue()),
                        suma(e.getValue().stream().map(Pago::getImporte).toList())))
                .toList();
    }

    /** Efectivo contado: el importe directo o la suma del recuento; si llegan los dos, tienen que coincidir. */
    private BigDecimal efectivoContado(CerrarCajaRequest request) {
        Map<String, Integer> recuento = recuentoLimpio(request.getRecuento());
        if (recuento == null) {
            if (request.getEfectivoContado() == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica el efectivo contado o el recuento por billetes y monedas");
            return request.getEfectivoContado();
        }
        BigDecimal suma = BigDecimal.ZERO;
        for (Map.Entry<String, Integer> e : recuento.entrySet()) {
            suma = suma.add(denominacion(e.getKey()).multiply(BigDecimal.valueOf(e.getValue())));
        }
        suma = suma.setScale(2, RoundingMode.HALF_UP);
        if (request.getEfectivoContado() != null && request.getEfectivoContado().compareTo(suma) != 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El recuento suma " + suma + " € y el efectivo contado dice " + request.getEfectivoContado() + " €");
        return suma;
    }

    private static BigDecimal denominacion(String texto) {
        try {
            BigDecimal valor = new BigDecimal(texto.trim().replace(',', '.'));
            for (BigDecimal d : DENOMINACIONES) if (d.compareTo(valor) == 0) return d;
        } catch (NumberFormatException ignorada) {
            // cae al error de abajo
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "«" + texto + "» no es un billete ni una moneda de euro");
    }

    /** Recuento sin las denominaciones a 0; null si no queda ninguna. Las claves se normalizan (0,5 → 0.50). */
    private static Map<String, Integer> recuentoLimpio(Map<String, Integer> recuento) {
        if (recuento == null) return null;
        Map<String, Integer> limpio = new LinkedHashMap<>();
        recuento.forEach((k, v) -> {
            BigDecimal d = denominacion(k);
            if (v != null && v > 0) limpio.merge(d.toPlainString(), v, Integer::sum);
        });
        return limpio.isEmpty() ? null : limpio;
    }

    /** Con arqueo ciego activo, todo lo que no es el dueño cuenta sin ver el efectivo esperado. */
    private boolean ciegoParaQuienPregunta() {
        boolean admin = Sesion.actual().map(s -> s.tipo() == TipoToken.ADMIN).orElse(false);
        return !admin && restauranteActual().isArqueoCiego();
    }

    /** Quita lo que delata el efectivo: totales, cobros, IVA y ventas por empleado. Se quedan tarjeta, Bizum y movimientos. */
    private static InformeCajaDto recortarParaArqueoCiego(InformeCajaDto informe) {
        informe.setCiego(true);
        informe.setTotalEfectivo(null);
        informe.setTotalGeneral(null);
        informe.setEfectivoNeto(null);
        informe.setPagos(null);
        informe.setIvas(null);
        informe.setPorEmpleado(null);
        return informe;
    }

    private Restaurante restauranteActual() {
        return restauranteRepository.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private static BigDecimal suma(List<BigDecimal> importes) {
        return importes.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal sumaPorMetodo(List<Pago> pagos, String metodo) {
        return suma(pagos.stream().filter(p -> metodo.equals(p.getMetodoPago())).map(Pago::getImporte).toList());
    }

    private static BigDecimal sumaMovimientos(List<MovimientoCaja> movimientos, TipoMovimiento tipo) {
        return suma(movimientos.stream().filter(m -> m.getTipo() == tipo).map(MovimientoCaja::getImporte).toList());
    }

    private PagoLogDto toPagoLogDto(Pago p) {
        PagoLogDto dto = new PagoLogDto();
        dto.setId(p.getId());
        dto.setFecha(p.getFechaCliente() != null ? p.getFechaCliente() : p.getFecha());
        dto.setSinConexion(p.getFechaCliente() != null);
        dto.setMesaNumero(p.getTicket().getMesa().getNumero());
        dto.setTicketId(p.getTicket().getId());
        dto.setMetodoPago(p.getMetodoPago());
        dto.setImporte(p.getImporte());
        return dto;
    }

    private MovimientoCajaDto toDto(MovimientoCaja m) {
        return new MovimientoCajaDto(m.getId(), m.getFecha(), m.getTipo(), m.getImporte(), m.getConcepto(), m.getEmpleadoNombre());
    }

    private CierreCajaDto toDto(CierreCaja c, boolean conDetalle) {
        CierreCajaDto dto = new CierreCajaDto();
        dto.setId(c.getId());
        dto.setNumero(c.getNumero());
        dto.setFechaInicio(c.getFechaInicio());
        dto.setFechaFin(c.getFechaFin());
        dto.setTotalEfectivo(c.getTotalEfectivo());
        dto.setTotalTarjeta(c.getTotalTarjeta());
        dto.setTotalBizum(c.getTotalBizum());
        dto.setTotalOtros(c.getTotalOtros());
        dto.setTotalGeneral(c.getTotalGeneral());
        dto.setNumPagos(c.getNumPagos());
        dto.setEntradas(c.getEntradas());
        dto.setSalidas(c.getSalidas());
        dto.setFondoCaja(c.getFondoCaja());
        dto.setEfectivoEsperado(c.getEfectivoEsperado());
        dto.setEfectivoContado(c.getEfectivoContado());
        dto.setDescuadre(c.getDescuadre());
        dto.setResponsable(c.getResponsable());
        dto.setNotas(c.getNotas());
        dto.setMesasAbiertas(c.getMesasAbiertas());
        dto.setForzadoPor(c.getForzadoPor());
        if (conDetalle && c.getInstantanea() != null) {
            Instantanea i = jsonMapper.readValue(c.getInstantanea(), Instantanea.class);
            dto.setInforme(i.informe());
            dto.setRecuento(i.recuento());
        }
        return dto;
    }

    /** Lo que se congela en el Z. */
    record Instantanea(InformeCajaDto informe, Map<String, Integer> recuento) {}
}
