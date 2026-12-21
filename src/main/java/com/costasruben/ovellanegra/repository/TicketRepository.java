package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    List<Ticket> findByMesaId(Long mesaId);
    Optional<Ticket> findByMesaIdAndPagadoFalse(Long mesaId);

    List<Ticket> findByNumeroIsNotNullAndFechaExpedicionOrderByIdDesc(LocalDate dia);

    List<Ticket> findByTicketRectificadoIdOrderByIdAsc(Long ticketOriginalId);

    boolean existsByMesaId(Long mesaId);
    boolean existsBySerieAndNumero(String serie, Long numero);
}
