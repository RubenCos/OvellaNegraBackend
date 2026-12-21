package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.LineaDevuelta;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LineaDevueltaRepository extends JpaRepository<LineaDevuelta, Long> {
    List<LineaDevuelta> findByTicketRectificativoTicketRectificadoId(Long ticketOriginalId);
    List<LineaDevuelta> findByTicketRectificativoId(Long ticketRectificativoId);
}
