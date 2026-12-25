package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.enums.TipoDispositivo;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.service.CobroService;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.FacturaCompletaService;
import com.costasruben.ovellanegra.service.Iva;
import com.costasruben.ovellanegra.service.NumeracionTicketService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class CobroServiceImpl implements CobroService {

    private static final BigDecimal INVITACION = new BigDecimal("100");

    private final TicketRepository ticketRepository;
    private final PagoRepository pagoRepository;
    private final PagoLineaRepository pagoLineaRepository;
    private final MesaRepository mesaRepository;
    private final ComandaRepository comandaRepository;
    private final LineaComandaRepository lineaComandaRepository;
    private final ComandaService comandaService;
    private final NumeracionTicketService numeracion;
    private final TiempoRealPublisher tiempoReal;
    private final VerifactuService verifactu;
    private final FacturaCompletaService facturasCompletas;
    private final DispositivoRepository dispositivos;

    @Override
    @Transactional
    public TicketDto generarTicketPorNumero(Integer mesaNumero) {
        Mesa mesa = bloquearMesaPorNumero(mesaNumero);
        return generarTicketParaMesa(mesa);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketDto obtenerTicketActivoPorNumero(Integer mesaNumero) {
        Mesa mesa = findMesaPorNumero(mesaNumero);
        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .orElseThrow(() -> new RestauranteException(
                        "No hay ticket pendiente para la mesa: " + mesaNumero));
        actualizarTotales(ticket, mesa.getId());
        return toDto(ticket, mesa);
    }

    @Override
    @Transactional
    public TicketDto generarTicket(Long mesaId) {
        Mesa mesa = mesaRepository.bloquear(mesaId)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + mesaId));
        return generarTicketParaMesa(mesa);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketDto obtenerTicketActivo(Long mesaId) {
        Mesa mesa = findMesa(mesaId);
        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesaId)
                .orElseThrow(() -> new RestauranteException(
                        "No hay ticket pendiente para la mesa: " + mesaId));
        actualizarTotales(ticket, mesaId);
        return toDto(ticket, mesa);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketDto pagar(PagarTicketRequest request) {
        Mesa mesa = bloquearMesaPorNumero(request.getMesaNumero());

        Ticket ticket = ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .orElseThrow(() -> new RestauranteException(
                        "La mesa " + request.getMesaNumero() + " no tiene nada por cobrar: ya la han cobrado."));

        // Recalcula por si se añadieron comandas después de emitir el ticket
        // (ej. una ronda extra mientras la mesa espera cobro).
        actualizarTotales(ticket, mesa.getId());

        BigDecimal pendiente = calcularPendiente(ticket);
        // Si el agregado ya llega a 0 pero quedan líneas sin desglosar (cobros
        // antiguos sin itemizar), se deja seguir para poder itemizarlas — de lo
        // contrario un ticket así quedaría bloqueado sin poder reconciliarse.
        if (pendiente.compareTo(BigDecimal.ZERO) <= 0 && todasLasLineasCobradas(mesa.getId())) {
            throw new RestauranteException("El ticket ya está pagado por completo");
        }

        // Si el importe supera lo pendiente (típico por redondeos al dividir la
        // cuenta), se topa al pendiente en lugar de rechazar el cobro.
        BigDecimal importe = request.getImporte().min(pendiente).setScale(2, RoundingMode.HALF_UP);

        Sesion autor = Sesion.actual().orElse(null);
        LocalDateTime ahora = LocalDateTime.now();
        Pago pago = Pago.builder()
                .ticket(ticket)
                .importe(importe)
                .metodoPago(request.getMetodoPago())
                .fecha(ahora)
                .fechaCliente(fechaCobroSinConexion(request, autor, ahora))
                .empleadoId(autor == null ? null : autor.empleadoId())
                .empleadoNombre(autor == null ? null : autor.empleadoNombre())
                .dispositivoSerie(autor == null ? null : autor.serie())
                .build();
        pagoRepository.save(pago);
        registrarLineasPagadas(pago, request.getLineas());

        ticket.getPagos().add(pago);
        actualizarMetodoPagoTicket(ticket, request.getMetodoPago());

        BigDecimal pagadoActual = ticket.getPagadoHastaAhora() != null
                ? ticket.getPagadoHastaAhora() : BigDecimal.ZERO;
        BigDecimal nuevoPagado = pagadoActual.add(importe).setScale(2, RoundingMode.HALF_UP);
        ticket.setPagadoHastaAhora(nuevoPagado);

        // El pago que deja el saldo a 0 se lleva las unidades que aún no cubría ningún pago:
        // así una cuenta dividida a partes iguales (pagos sin desglose) también cierra la mesa,
        // y cada plato queda asignado a algún cobro.
        BigDecimal saldo = ticket.getTotalConIva().subtract(nuevoPagado).setScale(2, RoundingMode.HALF_UP);
        boolean liquidado = saldo.compareTo(BigDecimal.ZERO) <= 0;
        if (liquidado) {
            liquidar(ticket, pago, mesa, request.getCliente(), request.getNumeroTicket(), pago.getFechaCliente(), pago.getFechaCliente() != null,
                    Boolean.TRUE.equals(request.getSigueEnCocina()));
        } else {
            if (request.getCliente() != null)
                throw new RestauranteException("Los datos del cliente van en el cobro que liquida la cuenta.");
            ticket.setPagado(false);
            tiempoReal.mesa(mesa); // los demás TPV guardan lo pagado de cada mesa, por si se quedan sin conexión
        }

        ticketRepository.save(ticket);

        TicketDto dto = toDto(ticket, mesa);
        dto.setUltimoRecibo(toReciboDto(pago, mesa));
        return dto;
    }

    /**
     * La cuenta queda a cero: el último pago se lleva los platos sin asignar, sale la factura y se libera la mesa.
     *
     * @param cobradaEl si se liquidó sin conexión, cuándo
     * @param yaCobrada el dinero ya está cobrado: no se puede rechazar por el importe
     * @param sigueEnCocina lo que falta por salir se queda en cocina y en barra, aunque la mesa quede libre
     */
    private void liquidar(Ticket ticket, Pago ultimo, Mesa mesa, ClienteDto cliente, Long numeroTicket,
                          LocalDateTime cobradaEl, boolean yaCobrada, boolean sigueEnCocina) {
        asignarLineasPendientes(ultimo, mesa.getId());
        ticket.setPagado(true);
        ticket.setPagadoHastaAhora(ticket.getTotalConIva());
        ticket.setFechaExpedicion((cobradaEl != null ? cobradaEl : LocalDateTime.now()).toLocalDate());
        facturasCompletas.alCobrar(ticket, cliente, yaCobrada);
        numeracion.asignar(ticket, numeroTicket); // la simplificada; una completa ya lleva número
        verifactu.registrar(ticket);
        cerrarComandasDeLaMesa(mesa, cobradaEl != null, sigueEnCocina);
    }

    @Override
    @Transactional
    public TicketDto descontar(Integer mesaNumero, DescuentoRequest req) {
        Mesa mesa = bloquearMesaPorNumero(mesaNumero);
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        List<LineaComanda> lineas = cobrables(comandas)
                .filter(l -> req.lineaId() == null || req.lineaId().equals(l.getId())).toList();
        if (lineas.isEmpty()) {
            if (req.lineaId() != null) throw new EntityNotFoundException("Línea no encontrada: " + req.lineaId());
            throw new RestauranteException("La mesa " + mesaNumero + " no tiene nada por cobrar.");
        }
        if (req.lineaId() == null && req.cantidad() != null)
            throw new RestauranteException("Para descontar unas unidades hay que indicar el plato.");

        String quien = Sesion.actual().map(Sesion::empleadoNombre).orElse("Administración");
        String motivo = req.motivo() == null || req.motivo().isBlank() ? null : req.motivo().trim();
        Map<Long, Integer> cobradas = cantidadCobradaPorLinea(comandas);
        boolean cambia = false;
        for (LineaComanda linea : lineas) {
            // Lo ya pagado se queda como se pagó.
            int libres = linea.getCantidad() - cobradas.getOrDefault(linea.getId(), 0);
            int unidades = req.cantidad() != null ? req.cantidad() : libres;
            if (req.lineaId() != null && (libres <= 0 || unidades > libres))
                throw new RestauranteException(libres <= 0 ? "Ese plato ya está cobrado."
                        : "De «" + linea.getPlato().getNombre() + "» solo quedan " + libres + " sin cobrar.");
            // Un descuento a toda la mesa no convierte en venta lo que ya estaba invitado.
            boolean invitada = linea.getDescuentoPorc() != null && linea.getDescuentoPorc().compareTo(INVITACION) == 0;
            if (libres <= 0 || (req.lineaId() == null && invitada && req.porcentaje().signum() > 0)) continue;
            LineaComanda rebajada = linea;
            if (unidades < linea.getCantidad()) {
                rebajada = lineaComandaRepository.save(linea.separar(unidades));
                linea.getComanda().getLineas().add(rebajada);
            }
            rebajada.aplicarDescuento(req.porcentaje(), motivo, quien);
            cambia = true;
        }
        if (!cambia) throw new RestauranteException("No queda nada que descontar en la mesa " + mesaNumero + ".");

        Ticket ticket = ticketPendiente(mesa);
        actualizarTotales(ticket, mesa.getId());
        if (ticket.getPagadoHastaAhora() != null && ticket.getTotalConIva().compareTo(ticket.getPagadoHastaAhora()) < 0)
            throw new RestauranteException("La cuenta quedaría por debajo de lo ya cobrado (" + ticket.getPagadoHastaAhora() + " €).");
        comandas.forEach(c -> comandaService.publicar(c.getId()));
        return toDto(ticketRepository.save(ticket), mesa);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketDto cerrarSinCobro(Integer mesaNumero, Long numeroTicket) {
        Mesa mesa = bloquearMesaPorNumero(mesaNumero);
        Ticket ticket = ticketPendiente(mesa);
        actualizarTotales(ticket, mesa.getId());
        if (comandaRepository.findComandasActivasPorMesa(mesa.getId()).isEmpty())
            throw new RestauranteException("La mesa " + mesaNumero + " no tiene nada que cerrar.");
        if (calcularPendiente(ticket).signum() > 0)
            throw new RestauranteException("Quedan " + calcularPendiente(ticket) + " € por cobrar en la mesa " + mesaNumero + ".");

        if (ticket.getPagos().isEmpty()) {
            // Todo invitado: no hay venta, así que tampoco factura. Queda apuntado en las líneas.
            TicketDto dto = toDto(ticket, mesa);
            cerrarComandasDeLaMesa(mesa, false, false);
            ticketRepository.delete(ticket);
            dto.setPagado(true);
            return dto;
        }
        liquidar(ticket, ticket.getPagos().getLast(), mesa, null, numeroTicket, null, true, false);
        return toDto(ticketRepository.save(ticket), mesa);
    }

    private Ticket ticketPendiente(Mesa mesa) {
        return ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .orElseThrow(() -> new RestauranteException("No hay ticket pendiente para la mesa: " + mesa.getNumero()));
    }

    @Override
    @Transactional(readOnly = true)
    public ReciboDto obtenerRecibo(Long pagoId) {
        Pago pago = pagoRepository.findById(pagoId)
                .orElseThrow(() -> new EntityNotFoundException("Pago no encontrado: " + pagoId));
        return toReciboDto(pago, pago.getTicket().getMesa());
    }

    /** Recibo imprimible de un pago concreto: lo que cubrió, cuánto y cómo. */
    private ReciboDto toReciboDto(Pago pago, Mesa mesa) {
        ReciboDto dto = new ReciboDto();
        dto.setNumero(pago.getId());
        dto.setTicketNumero(pago.getTicket().getNumeroCompleto());
        dto.setEmpleadoNombre(pago.getEmpleadoNombre());
        dto.setFecha(pago.getFechaCliente() != null ? pago.getFechaCliente() : pago.getFecha());
        dto.setSinConexion(pago.getFechaCliente() != null);
        dto.setMesaNumero(mesa.getNumero());
        dto.setMetodoPago(pago.getMetodoPago());
        dto.setImporte(pago.getImporte());
        dto.setLineas(pagoLineaRepository.findByPagoId(pago.getId()).stream().map(pl -> {
            ReciboLineaDto l = new ReciboLineaDto();
            l.setPlatoNombre(pl.getLinea().getPlato().getNombre());
            l.setCantidad(pl.getCantidad());
            l.setPrecioUnitario(pl.getLinea().getPrecioUnitario());
            l.setSubtotal(pl.getLinea().getPrecioUnitario().multiply(BigDecimal.valueOf(pl.getCantidad())));
            return l;
        }).toList());
        return dto;
    }

    /**
     * Hora real de un cobro hecho sin conexión: solo la de un dispositivo (la web no cobra
     * sin conexión) y nunca en el futuro (un reloj adelantado no puede fechar cobros por venir).
     */
    static LocalDateTime fechaCobroSinConexion(PagarTicketRequest request, Sesion autor, LocalDateTime ahora) {
        LocalDateTime cliente = request.getFechaHoraCliente();
        if (cliente == null || autor == null || autor.serie() == null || cliente.isAfter(ahora)) return null;
        return cliente;
    }

    /**
     * Persiste qué línea y cuántas unidades cubre este pago, para que al
     * reabrir el modal de cobro (o desde otro dispositivo) se sepa qué
     * platos concretos ya están pagados. Es opcional: si el frontend no
     * manda desglose, el pago sigue registrándose solo por importe agregado.
     */
    private void registrarLineasPagadas(Pago pago, List<PagarTicketRequest.LineaPagoRequest> lineas) {
        if (lineas == null) return;
        for (PagarTicketRequest.LineaPagoRequest l : lineas) {
            LineaComanda linea = lineaComandaRepository.getReferenceById(l.getLineaId());
            pagoLineaRepository.save(PagoLinea.builder().pago(pago).linea(linea).cantidad(l.getCantidad()).build());
        }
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

    private void asignarLineasPendientes(Pago pago, Long mesaId) {
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesaId);
        Map<Long, Integer> cobrado = cantidadCobradaPorLinea(comandas);
        cobrables(comandas).forEach(l -> {
            int resto = l.getCantidad() - cobrado.getOrDefault(l.getId(), 0);
            if (resto > 0)
                pagoLineaRepository.save(PagoLinea.builder().pago(pago).linea(l).cantidad(resto).build());
        });
    }

    /** True si cada línea sin cobrar de la mesa tiene ya toda su cantidad cubierta por PagoLinea. */
    private boolean todasLasLineasCobradas(Long mesaId) {
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesaId);
        Map<Long, Integer> cobradoPorLinea = cantidadCobradaPorLinea(comandas);
        return cobrables(comandas)
                .allMatch(l -> cobradoPorLinea.getOrDefault(l.getId(), 0) >= l.getCantidad());
    }

    /** Lo que se cobra: los platos de un menú van dentro de la línea del menú. */
    private static Stream<LineaComanda> cobrables(List<Comanda> comandas) {
        return comandas.stream().flatMap(c -> c.getLineas().stream()).filter(l -> !l.esDeMenu());
    }

    private Map<Long, Integer> cantidadCobradaPorLinea(List<Comanda> comandas) {
        List<Long> lineaIds = comandas.stream()
                .flatMap(c -> c.getLineas().stream())
                .map(LineaComanda::getId)
                .toList();
        if (lineaIds.isEmpty()) return Map.of();
        return pagoLineaRepository.findByLineaIdIn(lineaIds).stream()
                .collect(Collectors.groupingBy(pl -> pl.getLinea().getId(),
                        Collectors.summingInt(PagoLinea::getCantidad)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CobroAbiertoDto> abiertos() {
        return ticketRepository.findByPagadoFalseAndPagadoHastaAhoraGreaterThan(BigDecimal.ZERO).stream()
                .map(t -> new CobroAbiertoDto(t.getMesa().getId(), t.getPagadoHastaAhora())).toList();
    }

    private void cerrarComandasDeLaMesa(Mesa mesa, boolean yaServida, boolean sigueEnCocina) {
        // Se marca cada comanda vía ComandaService (en vez de guardarla
        // directamente) para que difunda el cambio por WebSocket a
        // /topic/cocina; si no, la pantalla de cocina no se entera del cobro
        // y la tarjeta se queda "colgada" en Listas hasta que alguien recarga.
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        comandas.forEach(c -> {
            // Un TPV que pone claves dice aparte qué se ha servido; con uno anterior, lo cobrado sin conexión ya salió.
            boolean llevaLaCuenta = c.getLineas().stream().anyMatch(l -> l.getClave() != null);
            if (mesa.esBarra()) comandaService.cerrarVentaRapida(c.getId(), yaServida && !llevaLaCuenta);
            else comandaService.marcarPagada(c.getId(), sigueEnCocina);
        });

        mesa.setEstado(EstadoMesa.LIBRE);
        mesaRepository.save(mesa);
        tiempoReal.mesa(mesa);
    }

    private TicketDto generarTicketParaMesa(Mesa mesa) {
        // Un TPV que vuelve de un corte puede pedir la cuenta de una mesa que otro ya cobró: no hay cuenta que abrir.
        if (comandaRepository.findComandasActivasPorMesa(mesa.getId()).isEmpty()) {
            ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId()).filter(t -> t.getPagos().isEmpty()).ifPresent(ticketRepository::delete);
            if (mesa.getEstado() != EstadoMesa.LIBRE) {
                mesa.setEstado(EstadoMesa.LIBRE);
                tiempoReal.mesa(mesa);
            }
            BigDecimal cero = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
            return toDto(Ticket.builder().mesa(mesa).subtotal(cero).totalConIva(cero).build(), mesa);
        }
        return ticketRepository.findByMesaIdAndPagadoFalse(mesa.getId())
                .map(t -> {
                    // Ticket ya emitido: refresca el total por si se añadieron
                    // comandas desde que se generó (si no, se queda "congelado"
                    // en 0 cuando se pidió antes de tener líneas activas).
                    actualizarTotales(t, mesa.getId());
                    return toDto(ticketRepository.save(t), mesa);
                })
                .orElseGet(() -> {
                    Ticket ticket = Ticket.builder()
                            .mesa(mesa)
                            .ivaPorc(new BigDecimal("10.00"))
                            .pagado(false)
                            .build();
                    actualizarTotales(ticket, mesa.getId());

                    mesa.setEstado(EstadoMesa.ESPERANDO_COBRO);
                    mesaRepository.save(mesa);
                    tiempoReal.mesa(mesa);

                    return toDto(ticketRepository.save(ticket), mesa);
                });
    }

    /** Recalcula subtotal/totalConIva de un ticket no pagado a partir de las comandas activas actuales de su mesa. */
    private void actualizarTotales(Ticket ticket, Long mesaId) {
        BigDecimal total = sumarLineas(mesaId);
        ticket.setSubtotal(Iva.base(total, ticket.getIvaPorc()));
        ticket.setTotalConIva(total);
    }

    private Mesa findMesa(Long mesaId) {
        return mesaRepository.findById(mesaId)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + mesaId));
    }

    private Mesa bloquearMesaPorNumero(Integer numero) {
        return mesaRepository.bloquearPorNumero(numero)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + numero));
    }

    private Mesa findMesaPorNumero(Integer numero) {
        return mesaRepository.findByNumero(numero)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + numero));
    }

    private BigDecimal sumarLineas(Long mesaId) {
        return comandaRepository.findComandasActivasPorMesa(mesaId).stream()
                .flatMap(c -> c.getLineas().stream())
                .map(l -> l.getPrecioUnitario().multiply(BigDecimal.valueOf(l.getCantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calcularPendiente(Ticket ticket) {
        BigDecimal pagado = ticket.getPagadoHastaAhora() != null
                ? ticket.getPagadoHastaAhora() : BigDecimal.ZERO;
        BigDecimal pendiente = ticket.getTotalConIva().subtract(pagado).setScale(2, RoundingMode.HALF_UP);
        return pendiente.max(BigDecimal.ZERO);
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
        dto.setTipoFactura(t.getTipoFactura());
        dto.setCliente(ClienteDto.of(t.getCliente()));
        dto.setNumeroCompleto(t.getNumeroCompleto());
        dto.setFechaExpedicion(t.getFechaExpedicion());
        dto.setLineas(mapLineas(t, mesa));
        dto.setPantallas(Arrays.stream(Responsable.values())
                .filter(r -> dispositivos.existsByTipoAndActivoTrue(TipoDispositivo.valueOf(r.name()))).toList());
        return dto;
    }

    private List<LineaComandaDto> mapLineas(Ticket ticket, Mesa mesa) {
        List<Comanda> comandas = comandaRepository.findComandasActivasPorMesa(mesa.getId());
        List<Long> lineaIds = comandas.stream()
                .flatMap(c -> c.getLineas().stream())
                .map(LineaComanda::getId)
                .toList();
        Map<Long, Integer> cobradoPorLinea = lineaIds.isEmpty() ? Map.of()
                : pagoLineaRepository.findByLineaIdIn(lineaIds).stream()
                        .collect(Collectors.groupingBy(pl -> pl.getLinea().getId(),
                                Collectors.summingInt(PagoLinea::getCantidad)));

        List<LineaComandaDto> result = new ArrayList<>();
        for (Comanda comanda : comandas) {
            for (LineaComanda linea : comanda.getLineas()) {
                if (linea.esDeMenu()) continue;
                LineaComandaDto dto = new LineaComandaDto();
                dto.setId(linea.getId());
                dto.setPlatoId(linea.getPlato().getId());
                dto.setPlatoNombre(linea.getPlato().getNombre());
                dto.setCantidad(linea.getCantidad());
                dto.setTamano(linea.getTamano());
                dto.setPrecioUnitario(linea.getPrecioUnitario());
                dto.setPrecioCarta(linea.getPrecioCarta());
                dto.setDescuentoPorc(linea.getDescuentoPorc());
                dto.setMotivoDescuento(linea.getMotivoDescuento());
                dto.setObservaciones(linea.getObservaciones());
                dto.setDetalle(linea.detalle());
                dto.setEstado(linea.getEstado());
                dto.setFechaHora(linea.getFechaHora());
                dto.setEntregada(linea.getEntregada());
                dto.setCantidadCobrada(cobradoPorLinea.getOrDefault(linea.getId(), 0));
                result.add(dto);
            }
        }
        return result;
    }
}