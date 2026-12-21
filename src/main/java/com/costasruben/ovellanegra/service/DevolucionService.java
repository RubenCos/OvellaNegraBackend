package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.DevolucionRequest;
import com.costasruben.ovellanegra.dto.FacturaDto;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Facturas emitidas y sus devoluciones. Una factura no se toca nunca: devolver, entero o por líneas,
 * emite una rectificativa R5 por diferencias (importes en negativo) con su registro Verifactu,
 * y un pago negativo que la caja resta.
 */
@Service
public class DevolucionService {

    private static final BigDecimal CIEN = new BigDecimal("100");

    private final TicketRepository tickets;
    private final PagoLineaRepository pagoLineas;
    private final LineaDevueltaRepository devueltas;
    private final RestauranteRepository restaurantes;
    private final NumeracionTicketService numeracion;
    private final VerifactuService verifactu;

    public DevolucionService(TicketRepository tickets, PagoLineaRepository pagoLineas,
                             LineaDevueltaRepository devueltas, RestauranteRepository restaurantes,
                             NumeracionTicketService numeracion, VerifactuService verifactu) {
        this.tickets = tickets;
        this.pagoLineas = pagoLineas;
        this.devueltas = devueltas;
        this.restaurantes = restaurantes;
        this.numeracion = numeracion;
        this.verifactu = verifactu;
    }

    @Transactional(readOnly = true)
    public List<FacturaDto> delDia(LocalDate dia) {
        return tickets.findByNumeroIsNotNullAndFechaExpedicionOrderByIdDesc(dia).stream()
                .map(t -> resumen(t)).toList();
    }

    @Transactional(readOnly = true)
    public FacturaDto detalle(Long ticketId) {
        return detalle(factura(ticketId));
    }

    @Transactional
    public FacturaDto devolver(Long ticketId, DevolucionRequest req) {
        // Una devolución a la vez por restaurante: dos no pueden devolver las mismas unidades.
        restaurantes.bloquear(TenantContext.requerido());
        Ticket original = factura(ticketId);
        if (esRectificativa(original))
            throw new RestauranteException("Una rectificativa no se devuelve: devuelve la factura original.");

        Map<Long, LineaComanda> lineas = new HashMap<>();
        Map<Long, Integer> quedan = new LinkedHashMap<>();
        for (PagoLinea pl : pagoLineas.findByPagoTicketId(original.getId())) {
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
            base = pedidas.entrySet().stream()
                    .map(e -> lineas.get(e.getKey()).getPrecioUnitario().multiply(BigDecimal.valueOf(e.getValue())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP).negate();
            total = base.multiply(BigDecimal.ONE.add(original.getIvaPorc().divide(CIEN, 4, RoundingMode.HALF_UP)))
                    .setScale(2, RoundingMode.HALF_UP);
        }

        Sesion autor = Sesion.actual().orElse(null);
        Ticket r5 = Ticket.builder()
                .mesa(original.getMesa())
                .ivaPorc(original.getIvaPorc())
                .subtotal(base)
                .totalConIva(total)
                .pagadoHastaAhora(total)
                .metodoPago(req.metodoPago())
                .pagado(true)
                .tipoFactura("R5")
                .ticketRectificado(original)
                .fechaExpedicion(LocalDate.now(VerifactuService.ZONA))
                .build();
        r5.getPagos().add(Pago.builder()
                .ticket(r5)
                .importe(total)
                .metodoPago(req.metodoPago())
                .fecha(LocalDateTime.now())
                .empleadoId(autor == null ? null : autor.empleadoId())
                .empleadoNombre(autor == null ? null : autor.empleadoNombre())
                .dispositivoSerie(autor == null ? null : autor.serie())
                .build());
        numeracion.asignarRectificativa(r5, original.getSerie());
        tickets.save(r5);
        pedidas.forEach((id, n) -> devueltas.save(new LineaDevuelta(r5, lineas.get(id), n)));
        verifactu.registrar(r5);
        return detalle(r5);
    }

    private Ticket factura(Long id) {
        Ticket t = tickets.findById(id).orElseThrow(() -> new EntityNotFoundException("Factura no encontrada: " + id));
        if (t.getNumero() == null) throw new RestauranteException("El ticket " + id + " aún no está cobrado.");
        return t;
    }

    private static boolean esRectificativa(Ticket t) {
        return "R5".equals(t.getTipoFactura());
    }

    private static BigDecimal suma(List<Ticket> ts, java.util.function.Function<Ticket, BigDecimal> campo) {
        return ts.stream().map(campo).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private FacturaDto detalle(Ticket t) {
        List<FacturaDto.LineaFactura> lineas = new ArrayList<>();
        List<FacturaDto> rectificativas = List.of();
        if (esRectificativa(t)) {
            for (LineaDevuelta d : devueltas.findByTicketRectificativoId(t.getId()))
                lineas.add(linea(d.getLinea(), d.getCantidad(), 0));
        } else {
            Map<Long, Integer> devuelto = new HashMap<>();
            for (LineaDevuelta d : devueltas.findByTicketRectificativoTicketRectificadoId(t.getId()))
                devuelto.merge(d.getLinea().getId(), d.getCantidad(), Integer::sum);
            Map<Long, LineaComanda> porId = new LinkedHashMap<>();
            Map<Long, Integer> cobradas = new HashMap<>();
            for (PagoLinea pl : pagoLineas.findByPagoTicketId(t.getId())) {
                porId.put(pl.getLinea().getId(), pl.getLinea());
                cobradas.merge(pl.getLinea().getId(), pl.getCantidad(), Integer::sum);
            }
            porId.forEach((id, l) -> lineas.add(linea(l, cobradas.get(id), devuelto.getOrDefault(id, 0))));
            rectificativas = tickets.findByTicketRectificadoIdOrderByIdAsc(t.getId()).stream().map(this::resumen).toList();
        }
        return dto(t, lineas, rectificativas);
    }

    private static FacturaDto.LineaFactura linea(LineaComanda l, int cantidad, int devueltas) {
        return new FacturaDto.LineaFactura(l.getId(), l.getPlato().getNombre(), l.getPrecioUnitario(), cantidad, devueltas);
    }

    private FacturaDto resumen(Ticket t) {
        return dto(t, null, null);
    }

    private static FacturaDto dto(Ticket t, List<FacturaDto.LineaFactura> lineas, List<FacturaDto> rectificativas) {
        Ticket o = t.getTicketRectificado();
        return new FacturaDto(t.getId(), t.getNumeroCompleto(), t.getTipoFactura() == null ? "F2" : t.getTipoFactura(),
                VerifactuService.fechaExpedicion(t), t.getMesa().getNumero(), t.getSubtotal(), t.getIvaPorc(),
                t.getTotalConIva(), t.getMetodoPago(), o == null ? null : o.getNumeroCompleto(),
                o == null ? null : VerifactuService.fechaExpedicion(o), lineas, rectificativas);
    }
}
