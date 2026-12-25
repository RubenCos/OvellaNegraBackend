package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Pago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface PagoRepository extends JpaRepository<Pago, Long> {

    /** Cada fila es [forma de pago, importe]. Por la hora en que llegó el cobro, como la caja. */
    @Query("select p.metodoPago, sum(p.importe) from Pago p where p.fecha >= :desde and p.fecha < :hasta group by p.metodoPago")
    List<Object[]> cobradoPorMetodo(@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta);

    /** Cada fila es [id de la factura, cuándo se cobró]: el último pago, con la hora del TPV si fue sin conexión. Lo que deshace una anulada no cuenta. */
    @Query("select p.ticket.id, max(coalesce(p.fechaCliente, p.fecha)) from Pago p where p.ticket.id in :tickets and p.importe * p.ticket.totalConIva > 0 group by p.ticket.id")
    List<Object[]> cobradas(@Param("tickets") Collection<Long> tickets);

    @Query("select coalesce(sum(p.importe), 0) from Pago p where p.ticket.id = :ticketId")
    BigDecimal sumImportesByTicket(@Param("ticketId") Long ticketId);

    /**
     * Pagos de un periodo con ticket y mesa precargados (evita N+1 al mapear
     * mesaNumero/ticketId en el log de caja).
     */
    @Query("""
        SELECT p FROM Pago p JOIN FETCH p.ticket t JOIN FETCH t.mesa
        WHERE p.fecha BETWEEN :desde AND :hasta
        ORDER BY p.fecha ASC
        """)
    List<Pago> findByFechaBetweenConTicketYMesa(@Param("desde") LocalDateTime desde,
                                                 @Param("hasta") LocalDateTime hasta);
}
