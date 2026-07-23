package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.PagarTicketRequest;
import com.costasruben.ovellanegra.dto.ReciboDto;
import com.costasruben.ovellanegra.dto.TicketDto;

public interface CobroService {

    /** Genera (o recupera) el ticket pendiente por ID interno de mesa */
    TicketDto generarTicket(Long mesaId);

    /** Genera (o recupera) el ticket pendiente por número visible de mesa */
    TicketDto generarTicketPorNumero(Integer mesaNumero);

    /** Registra el pago y libera la mesa */
    TicketDto pagar(PagarTicketRequest request);

    /** Consulta ticket activo por ID interno */
    TicketDto obtenerTicketActivo(Long mesaId);

    /** Consulta ticket activo por número visible de mesa */
    TicketDto obtenerTicketActivoPorNumero(Integer mesaNumero);

    /** Recibo imprimible de un pago concreto (reimpresión, consulta posterior). */
    ReciboDto obtenerRecibo(Long pagoId);
}