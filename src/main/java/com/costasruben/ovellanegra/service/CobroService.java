package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.CobroAbiertoDto;
import com.costasruben.ovellanegra.dto.PagarTicketRequest;
import com.costasruben.ovellanegra.dto.ReciboDto;
import com.costasruben.ovellanegra.dto.DescuentoRequest;
import com.costasruben.ovellanegra.dto.TicketDto;

import java.util.List;

public interface CobroService {

    /** Genera (o recupera) el ticket pendiente por ID interno de mesa */
    TicketDto generarTicket(Long mesaId);

    /** Genera (o recupera) el ticket pendiente por número visible de mesa */
    TicketDto generarTicketPorNumero(Integer mesaNumero);

    /** Las mesas a medio cobrar, con lo que ya han pagado. */
    List<CobroAbiertoDto> abiertos();

    /** Registra el pago y libera la mesa */
    TicketDto pagar(PagarTicketRequest request);

    /** Descuento o invitación sobre lo que queda por cobrar: una línea, unas unidades suyas o toda la mesa. */
    TicketDto descontar(Integer mesaNumero, DescuentoRequest request);

    /**
     * Cierra una mesa sin nada pendiente porque lo que queda está invitado. Si hubo algún cobro sale su
     * factura; si todo es invitación, no hay factura.
     */
    TicketDto cerrarSinCobro(Integer mesaNumero, Long numeroTicket);

    /** Consulta ticket activo por ID interno */
    TicketDto obtenerTicketActivo(Long mesaId);

    /** Consulta ticket activo por número visible de mesa */
    TicketDto obtenerTicketActivoPorNumero(Integer mesaNumero);

    /** Recibo imprimible de un pago concreto (reimpresión, consulta posterior). */
    ReciboDto obtenerRecibo(Long pagoId);
}