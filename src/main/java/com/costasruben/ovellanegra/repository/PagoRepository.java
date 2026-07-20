package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Pago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface PagoRepository extends JpaRepository<Pago, Long> {

    @Query("select coalesce(sum(p.importe), 0) from Pago p where p.ticket.id = :ticketId")
    BigDecimal sumImportesByTicket(@Param("ticketId") Long ticketId);
}
