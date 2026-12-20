package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.dto.CerrarCajaRequest;
import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.dto.InformeCajaDto;
import com.costasruben.ovellanegra.dto.PagoLogDto;
import com.costasruben.ovellanegra.entities.CierreCaja;
import com.costasruben.ovellanegra.entities.Pago;
import com.costasruben.ovellanegra.repository.CierreCajaRepository;
import com.costasruben.ovellanegra.repository.PagoRepository;
import com.costasruben.ovellanegra.service.CajaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CajaServiceImpl implements CajaService {

    private static final String EFECTIVO = "EFECTIVO";
    private static final String TARJETA = "TARJETA";
    private static final String BIZUM = "BIZUM";

    private final PagoRepository pagoRepository;
    private final CierreCajaRepository cierreCajaRepository;

    @Override
    @Transactional(readOnly = true)
    public InformeCajaDto obtenerInformeHoy() {
        return construirInforme(inicioPeriodoActual(), LocalDateTime.now());
    }

    @Override
    @Transactional
    public CierreCajaDto cerrarCaja(CerrarCajaRequest request) {
        InformeCajaDto informe = construirInforme(inicioPeriodoActual(), LocalDateTime.now());

        BigDecimal descuadre = request.getEfectivoContado()
                .subtract(request.getFondoCaja())
                .subtract(informe.getTotalEfectivo())
                .setScale(2, RoundingMode.HALF_UP);

        CierreCaja cierre = CierreCaja.builder()
                .fechaInicio(informe.getDesde())
                .fechaFin(informe.getHasta())
                .totalEfectivo(informe.getTotalEfectivo())
                .totalTarjeta(informe.getTotalTarjeta())
                .totalBizum(informe.getTotalBizum())
                .totalOtros(informe.getTotalOtros())
                .totalGeneral(informe.getTotalGeneral())
                .numPagos(informe.getNumPagos())
                .fondoCaja(request.getFondoCaja())
                .efectivoContado(request.getEfectivoContado())
                .descuadre(descuadre)
                // Si no lo escriben, firma quien cierra (encargado con su PIN).
                .responsable(request.getResponsable() != null && !request.getResponsable().isBlank()
                        ? request.getResponsable()
                        : Sesion.actual().map(Sesion::empleadoNombre).orElse(null))
                .notas(request.getNotas())
                .build();

        CierreCaja saved = cierreCajaRepository.save(cierre);
        log.info("Caja cerrada: periodo {} — {}, descuadre {}", cierre.getFechaInicio(), cierre.getFechaFin(), descuadre);
        return toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CierreCajaDto> listarCierres() {
        return cierreCajaRepository.findAllByOrderByFechaFinDesc().stream().map(this::toDto).toList();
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

        BigDecimal totalEfectivo = sumaPorMetodo(pagos, EFECTIVO);
        BigDecimal totalTarjeta = sumaPorMetodo(pagos, TARJETA);
        BigDecimal totalBizum = sumaPorMetodo(pagos, BIZUM);
        BigDecimal totalGeneral = pagos.stream().map(Pago::getImporte)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalOtros = totalGeneral
                .subtract(totalEfectivo).subtract(totalTarjeta).subtract(totalBizum);

        InformeCajaDto dto = new InformeCajaDto();
        dto.setDesde(desde);
        dto.setHasta(hasta);
        dto.setPagos(pagos.stream().map(this::toPagoLogDto).toList());
        dto.setTotalEfectivo(totalEfectivo);
        dto.setTotalTarjeta(totalTarjeta);
        dto.setTotalBizum(totalBizum);
        dto.setTotalOtros(totalOtros);
        dto.setTotalGeneral(totalGeneral);
        dto.setNumPagos(pagos.size());
        return dto;
    }

    private BigDecimal sumaPorMetodo(List<Pago> pagos, String metodo) {
        return pagos.stream()
                .filter(p -> metodo.equals(p.getMetodoPago()))
                .map(Pago::getImporte)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private PagoLogDto toPagoLogDto(Pago p) {
        PagoLogDto dto = new PagoLogDto();
        dto.setId(p.getId());
        dto.setFecha(p.getFecha());
        dto.setMesaNumero(p.getTicket().getMesa().getNumero());
        dto.setTicketId(p.getTicket().getId());
        dto.setMetodoPago(p.getMetodoPago());
        dto.setImporte(p.getImporte());
        return dto;
    }

    private CierreCajaDto toDto(CierreCaja c) {
        CierreCajaDto dto = new CierreCajaDto();
        dto.setId(c.getId());
        dto.setFechaInicio(c.getFechaInicio());
        dto.setFechaFin(c.getFechaFin());
        dto.setTotalEfectivo(c.getTotalEfectivo());
        dto.setTotalTarjeta(c.getTotalTarjeta());
        dto.setTotalBizum(c.getTotalBizum());
        dto.setTotalOtros(c.getTotalOtros());
        dto.setTotalGeneral(c.getTotalGeneral());
        dto.setNumPagos(c.getNumPagos());
        dto.setFondoCaja(c.getFondoCaja());
        dto.setEfectivoContado(c.getEfectivoContado());
        dto.setDescuadre(c.getDescuadre());
        dto.setResponsable(c.getResponsable());
        dto.setNotas(c.getNotas());
        return dto;
    }
}
