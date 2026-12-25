package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.ClienteDto;
import com.costasruben.ovellanegra.dto.DevolucionRequest;
import com.costasruben.ovellanegra.dto.FacturaDto;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Facturas emitidas y sus devoluciones. Una factura no se toca nunca: devolver, entero o por líneas,
 * emite una rectificativa por diferencias (importes en negativo) con su registro Verifactu, y un pago
 * negativo que la caja resta: R5 si la factura es simplificada y R1, a nombre del cliente, si es completa.
 */
@Service
public class DevolucionService {

    private final TicketRepository tickets;
    private final PagoRepository pagos;
    private final PagoLineaRepository pagoLineas;
    private final LineaDevueltaRepository devueltas;
    private final RestauranteRepository restaurantes;
    private final NumeracionTicketService numeracion;
    private final VerifactuService verifactu;

    public DevolucionService(TicketRepository tickets, PagoRepository pagos, PagoLineaRepository pagoLineas,
                             LineaDevueltaRepository devueltas, RestauranteRepository restaurantes,
                             NumeracionTicketService numeracion, VerifactuService verifactu) {
        this.tickets = tickets;
        this.pagos = pagos;
        this.pagoLineas = pagoLineas;
        this.devueltas = devueltas;
        this.restaurantes = restaurantes;
        this.numeracion = numeracion;
        this.verifactu = verifactu;
    }

    @Transactional(readOnly = true)
    public List<FacturaDto> delDia(LocalDate dia) {
        return resumenes(tickets.findByNumeroIsNotNullAndFechaExpedicionOrderByIdDesc(dia));
    }

    @Transactional(readOnly = true)
    public FacturaDto detalle(Long ticketId) {
        return detalle(factura(ticketId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FacturaDto devolver(Long ticketId, DevolucionRequest req) {
        // Una devolución a la vez por restaurante: dos no pueden devolver las mismas unidades.
        restaurantes.bloquear(TenantContext.requerido());
        Ticket original = factura(ticketId);
        if (original.esRectificativa())
            throw new RestauranteException("Una rectificativa no se devuelve: devuelve la factura original.");
        exigirEnVigor(original);

        Map<Long, LineaComanda> lineas = new HashMap<>();
        Map<Long, Integer> quedan = new LinkedHashMap<>();
        for (PagoLinea pl : pagoLineas.findByPagoTicketId(original.venta().getId())) {
            lineas.put(pl.getLinea().getId(), pl.getLinea());
            quedan.merge(pl.getLinea().getId(), pl.getCantidad(), Integer::sum);
        }
        for (LineaDevuelta d : devueltas.findByTicketRectificativoTicketRectificadoId(original.getId()))
            quedan.merge(d.getLinea().getId(), -d.getCantidad(), Integer::sum);

        Map<Long, Integer> pedidas = new LinkedHashMap<>();
        if (req.lineas() == null || req.lineas().isEmpty()) {
            quedan.forEach((id, n) -> { if (n > 0) pedidas.put(id, n); });
        } else {
            for (DevolucionRequest.LineaDevolucion l : req.lineas()) pedidas.merge(l.lineaId(), l.cantidad(), Integer::sum);
            pedidas.forEach((id, n) -> {
                int resto = quedan.getOrDefault(id, 0);
                if (!lineas.containsKey(id))
                    throw new RestauranteException("La línea " + id + " no está en la factura " + original.getNumeroCompleto() + ".");
                if (n > resto)
                    throw new RestauranteException("De «" + lineas.get(id).getPlato().getNombre() + "» solo quedan "
                            + resto + " por devolver.");
            });
        }
        if (pedidas.isEmpty())
            throw new RestauranteException("La factura " + original.getNumeroCompleto() + " ya está devuelta entera.");

        boolean devuelveTodo = quedan.entrySet().stream().allMatch(e -> e.getValue().equals(pedidas.getOrDefault(e.getKey(), 0)));
        BigDecimal base, total;
        if (devuelveTodo) {
            // Lo que falta exactamente, para que factura y rectificativas sumen cero sin céntimos sueltos.
            List<Ticket> previas = tickets.findByTicketRectificadoIdOrderByIdAsc(original.getId());
            base = original.getSubtotal().add(suma(previas, Ticket::getSubtotal)).negate();
            total = original.getTotalConIva().add(suma(previas, Ticket::getTotalConIva)).negate();
        } else {
            total = pedidas.entrySet().stream()
                    .map(e -> lineas.get(e.getKey()).getPrecioUnitario().multiply(BigDecimal.valueOf(e.getValue())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP).negate();
            base = Iva.base(total, original.getIvaPorc());
        }
        if (total.signum() == 0)
            throw new RestauranteException("Eso estaba invitado: no hay dinero que devolver.");

        Ticket rectificativa = Ticket.builder()
                .mesa(original.getMesa())
                .ivaPorc(original.getIvaPorc())
                .subtotal(base)
                .totalConIva(total)
                .pagadoHastaAhora(total)
                .metodoPago(req.metodoPago())
                .pagado(true)
                .tipoFactura(original.esCompleta() ? "R1" : "R5")
                .cliente(original.getCliente())
                .ticketRectificado(original)
                .motivoDevolucion(req.motivo() == null || req.motivo().isBlank() ? null : req.motivo().trim())
                .fechaExpedicion(LocalDate.now(VerifactuService.ZONA))
                .build();
        rectificativa.getPagos().add(pago(rectificativa, total, req.metodoPago()));
        numeracion.asignarRectificativa(rectificativa, original.getSerie());
        tickets.save(rectificativa);
        pedidas.forEach((id, n) -> devueltas.save(new LineaDevuelta(rectificativa, lineas.get(id), n)));
        verifactu.registrar(rectificativa);
        return detalle(rectificativa);
    }

    /** Dinero que sale de la caja por esa factura, a nombre de quien hace la petición. */
    static Pago pago(Ticket ticket, BigDecimal importe, String metodoPago) {
        Sesion autor = Sesion.actual().orElse(null);
        return Pago.builder()
                .ticket(ticket)
                .importe(importe)
                .metodoPago(metodoPago)
                .fecha(LocalDateTime.now())
                .empleadoId(autor == null ? null : autor.empleadoId())
                .empleadoNombre(autor == null ? null : autor.empleadoNombre())
                .dispositivoSerie(autor == null ? null : autor.serie())
                .build();
    }

    /** Ni anulada ni canjeada por una completa: sobre esas ya no se puede hacer nada. */
    void exigirEnVigor(Ticket t) {
        if (t.getFechaAnulacion() != null)
            throw new RestauranteException("La factura " + t.getNumeroCompleto() + " está anulada.");
        String completa = sustitutas(List.of(t)).get(t.getId());
        if (completa != null)
            throw new RestauranteException("La factura " + t.getNumeroCompleto() + " se canjeó por la " + completa + ": abre esa.");
    }

    Ticket factura(Long id) {
        Ticket t = tickets.findById(id).orElseThrow(() -> new EntityNotFoundException("Factura no encontrada: " + id));
        if (t.getNumero() == null) throw new RestauranteException("El ticket " + id + " aún no está cobrado.");
        return t;
    }

    /** De cada factura canjeada, el número de la completa que vale en su lugar. */
    private Map<Long, String> sustitutas(List<Ticket> ts) {
        if (ts.isEmpty()) return Map.of();
        return tickets.findByTicketOrigenIdInAndFechaAnulacionIsNull(ts.stream().map(Ticket::getId).toList()).stream()
                .collect(Collectors.toMap(c -> c.getTicketOrigen().getId(), Ticket::getNumeroCompleto, (a, b) -> b));
    }

    private static BigDecimal suma(List<Ticket> ts, java.util.function.Function<Ticket, BigDecimal> campo) {
        return ts.stream().map(campo).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    FacturaDto detalle(Ticket t) {
        List<FacturaDto.LineaFactura> lineas = new ArrayList<>();
        List<FacturaDto> rectificativas = List.of();
        if (t.esRectificativa()) {
            for (LineaDevuelta d : devueltas.findByTicketRectificativoId(t.getId()))
                lineas.add(linea(d.getLinea(), d.getCantidad(), 0));
        } else {
            Map<Long, Integer> devuelto = new HashMap<>();
            for (LineaDevuelta d : devueltas.findByTicketRectificativoTicketRectificadoId(t.getId()))
                devuelto.merge(d.getLinea().getId(), d.getCantidad(), Integer::sum);
            Map<Long, LineaComanda> porId = new LinkedHashMap<>();
            Map<Long, Integer> cobradas = new HashMap<>();
            for (PagoLinea pl : pagoLineas.findByPagoTicketId(t.venta().getId())) {
                porId.put(pl.getLinea().getId(), pl.getLinea());
                cobradas.merge(pl.getLinea().getId(), pl.getCantidad(), Integer::sum);
            }
            porId.forEach((id, l) -> lineas.add(linea(l, cobradas.get(id), devuelto.getOrDefault(id, 0))));
            rectificativas = resumenes(tickets.findByTicketRectificadoIdOrderByIdAsc(t.getId()));
        }
        return dto(t, horas(List.of(t)), sustitutas(List.of(t)).get(t.getId()), lineas, rectificativas);
    }

    private static FacturaDto.LineaFactura linea(LineaComanda l, int cantidad, int devueltas) {
        return new FacturaDto.LineaFactura(l.getId(), l.getPlato().getNombre() + (l.getTamano() == TamanoRacion.MEDIA ? " ½" : ""),
                l.detalle(), l.getPrecioUnitario(), l.getPrecioCarta(), l.getDescuentoPorc(), cantidad, devueltas);
    }

    private List<FacturaDto> resumenes(List<Ticket> ts) {
        Map<Long, String> sustitutas = sustitutas(ts);
        Map<Long, LocalDateTime> horas = horas(ts);
        return ts.stream().map(t -> dto(t, horas, sustitutas.get(t.getId()), null, null)).toList();
    }

    private Map<Long, LocalDateTime> horas(List<Ticket> ts) {
        if (ts.isEmpty()) return Map.of();
        return pagos.cobradas(ts.stream().map(Ticket::getId).toList()).stream()
                .collect(Collectors.toMap(f -> (Long) f[0], f -> (LocalDateTime) f[1]));
    }

    private static FacturaDto dto(Ticket t, Map<Long, LocalDateTime> horas, String sustituidaPor, List<FacturaDto.LineaFactura> lineas, List<FacturaDto> rectificativas) {
        Ticket o = t.getTicketRectificado();
        return new FacturaDto(t.getId(), t.getNumeroCompleto(), t.getTipoFactura() == null ? "F2" : t.getTipoFactura(),
                VerifactuService.fechaExpedicion(t), horas.getOrDefault(t.getId(), t.getFechaEmision()), t.getMesa().getNumero(), t.getSubtotal(), t.getIvaPorc(),
                t.getTotalConIva(), t.getMetodoPago(), o == null ? null : o.getNumeroCompleto(),
                o == null ? null : VerifactuService.fechaExpedicion(o),
                ClienteDto.of(t.getCliente()), "F3".equals(t.getTipoFactura()) ? t.venta().getNumeroCompleto() : null,
                sustituidaPor, t.getFechaAnulacion(), t.getMotivoAnulacion(), t.getMotivoDevolucion(), lineas, rectificativas);
    }
}
