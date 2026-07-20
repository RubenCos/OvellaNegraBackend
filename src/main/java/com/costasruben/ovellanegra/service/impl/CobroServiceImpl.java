package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.service.CobroService;
import com.costasruben.ovellanegra.service.ComandaService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CobroServiceImpl implements CobroService {

    private final TicketRepository ticketRepository;
    private final PagoRepository pagoRepository;
    private final MesaRepository mesaRepository;
    private final ComandaRepository comandaRepository;
    private final ComandaService comandaService;

    @Override
    @Transactional
    public TicketDto generarTicketPorNumero(Integer mesaNumero) {
        Mesa mesa = findMesaPorNumero(mesaNumero);
        return generarTicketParaMesa(mesa);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketDto obtenerTicketActivoPorNumero(Integer mesaNumero) {
        Mesa mesa = findMesaPorNumero(mesaNumero);
        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .orElseThrow(() -> new RestauranteException(
                        "No hay ticket pendiente para la mesa: " + mesaNumero));
        return toDto(ticket, mesa);
    }

    @Override
    @Transactional
    public TicketDto generarTicket(Long mesaId) {
        Mesa mesa = findMesa(mesaId);
        return generarTicketParaMesa(mesa);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketDto obtenerTicketActivo(Long mesaId) {
        Mesa mesa = findMesa(mesaId);
        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesaId)
                .orElseThrow(() -> new RestauranteException(
                        "No hay ticket pendiente para la mesa: " + mesaId));
        return toDto(ticket, mesa);
    }

    @Override
    @Transactional
    public TicketDto pagar(PagarTicketRequest request) {
        Mesa mesa = findMesaPorNumero(request.getMesaNumero());

        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .orElseThrow(() -> new RestauranteException(
                        "No hay ticket pendiente para la mesa: " + request.getMesaNumero()));

        BigDecimal pendiente = calcularPendiente(ticket);
        if (pendiente.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RestauranteException("El ticket ya está pagado por completo");
        }

        // Si el importe supera lo pendiente (típico por redondeos al dividir la
        // cuenta), se topa al pendiente en lugar de rechazar el cobro.
        BigDecimal importe = request.getImporte().min(pendiente).setScale(2, RoundingMode.HALF_UP);

        Pago pago = Pago.builder()
                .ticket(ticket)
                .importe(importe)
                .metodoPago(request.getMetodoPago())
                .fecha(LocalDateTime.now())
                .build();
        pagoRepository.save(pago);

        ticket.getPagos().add(pago);
        actualizarMetodoPagoTicket(ticket, request.getMetodoPago());

        BigDecimal pagadoActual = ticket.getPagadoHastaAhora() != null
                ? ticket.getPagadoHastaAhora() : BigDecimal.ZERO;
        BigDecimal nuevoPagado = pagadoActual.add(importe).setScale(2, RoundingMode.HALF_UP);
        ticket.setPagadoHastaAhora(nuevoPagado);

        BigDecimal saldo = ticket.getTotalConIva().subtract(nuevoPagado).setScale(2, RoundingMode.HALF_UP);
        if (saldo.compareTo(BigDecimal.ZERO) <= 0) {
            ticket.setPagado(true);
            ticket.setPagadoHastaAhora(ticket.getTotalConIva());
            cerrarComandasDeLaMesa(mesa);
        } else {
            ticket.setPagado(false);
        }

        ticketRepository.save(ticket);

        return toDto(ticket, mesa);
    }

    /**
     * En pagos divididos cada persona puede usar un método distinto; si el
     * ticket ya tenía uno registrado y difiere del nuevo, se marca "MIXTO"
     * en vez de sobrescribirlo silenciosamente.
     */
    private void actualizarMetodoPagoTicket(Ticket ticket, String metodoPago) {
        String actual = ticket.getMetodoPago();
        if (actual == null || actual.equals(metodoPago)) {
            ticket.setMetodoPago(metodoPago);
        } else if (!actual.equals("MIXTO")) {
            ticket.setMetodoPago("MIXTO");
        }
    }

    private void cerrarComandasDeLaMesa(Mesa mesa) {
        // Se marca cada comanda vía ComandaService (en vez de guardarla
        // directamente) para que difunda el cambio por WebSocket a
        // /topic/cocina; si no, la pantalla de cocina no se entera del cobro
        // y la tarjeta se queda "colgada" en Listas hasta que alguien recarga.
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        comandas.forEach(c -> comandaService.cambiarEstado(c.getId(), EstadoComanda.ENTREGADO));

        mesa.setEstado(EstadoMesa.LIBRE);
        mesaRepository.save(mesa);
    }

    private TicketDto generarTicketParaMesa(Mesa mesa) {
        return ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .map(t -> toDto(t, mesa))
                .orElseGet(() -> {
                    BigDecimal subtotal = calcularSubtotal(mesa.getId());
                    BigDecimal ivaPorc = new BigDecimal("10.00");
                    BigDecimal totalConIva = subtotal
                            .multiply(BigDecimal.ONE.add(
                                    ivaPorc.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP)))
                            .setScale(2, RoundingMode.HALF_UP);

                    Ticket ticket = Ticket.builder()
                            .mesa(mesa)
                            .subtotal(subtotal)
                            .ivaPorc(ivaPorc)
                            .totalConIva(totalConIva)
                            .pagado(false)
                            .build();

                    mesa.setEstado(EstadoMesa.ESPERANDO_COBRO);
                    mesaRepository.save(mesa);

                    return toDto(ticketRepository.save(ticket), mesa);
                });
    }

    private Mesa findMesa(Long mesaId) {
        return mesaRepository.findById(mesaId)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + mesaId));
    }

    private Mesa findMesaPorNumero(Integer numero) {
        return mesaRepository.findByNumero(numero)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + numero));
    }

    private BigDecimal calcularSubtotal(Long mesaId) {
        return comandaRepository.findComandasActivasPorMesa(mesaId).stream()
                .flatMap(c -> c.getLineas().stream())
                .map(l -> l.getPrecioUnitario().multiply(BigDecimal.valueOf(l.getCantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calcularPendiente(Ticket ticket) {
        BigDecimal pagado = ticket.getPagadoHastaAhora() != null
                ? ticket.getPagadoHastaAhora() : BigDecimal.ZERO;
        return ticket.getTotalConIva().subtract(pagado).setScale(2, RoundingMode.HALF_UP);
    }

    private TicketDto toDto(Ticket t, Mesa mesa) {
        TicketDto dto = new TicketDto();
        dto.setId(t.getId());
        dto.setMesaId(mesa.getId());
        dto.setMesaNumero(mesa.getNumero());
        dto.setFechaEmision(t.getFechaEmision());
        dto.setSubtotal(t.getSubtotal());
        dto.setIvaPorc(t.getIvaPorc());
        dto.setTotalConIva(t.getTotalConIva());
        dto.setPagadoHastaAhora(t.getPagadoHastaAhora());
        dto.setPendiente(calcularPendiente(t));
        dto.setMetodoPago(t.getMetodoPago());
        dto.setPagado(t.getPagado());
        dto.setLineas(mapLineas(t, mesa));
        return dto;
    }

    private List<LineaComandaDto> mapLineas(Ticket ticket, Mesa mesa) {
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        List<LineaComandaDto> result = new ArrayList<>();
        for (Comanda comanda : comandas) {
            for (LineaComanda linea : comanda.getLineas()) {
                LineaComandaDto dto = new LineaComandaDto();
                dto.setId(linea.getId());
                dto.setPlatoId(linea.getPlato().getId());
                dto.setPlatoNombre(linea.getPlato().getNombre());
                dto.setCantidad(linea.getCantidad());
                dto.setPrecioUnitario(linea.getPrecioUnitario());
                dto.setObservaciones(linea.getObservaciones());
                dto.setEstado(linea.getEstado());
                result.add(dto);
            }
        }
        return result;
    }
}