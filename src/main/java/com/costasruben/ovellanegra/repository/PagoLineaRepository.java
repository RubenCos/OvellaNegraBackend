package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.PagoLinea;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PagoLineaRepository extends JpaRepository<PagoLinea, Long> {

    @Query("SELECT pl FROM PagoLinea pl WHERE pl.linea.id IN :lineaIds")
    List<PagoLinea> findByLineaIdIn(@Param("lineaIds") List<Long> lineaIds);

    List<PagoLinea> findByPagoId(Long pagoId);

    List<PagoLinea> findByPagoTicketId(Long ticketId);
}
