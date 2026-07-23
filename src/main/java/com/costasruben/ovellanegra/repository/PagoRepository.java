package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Pago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface PagoRepository extends JpaRepository<Pago, Long> {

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
