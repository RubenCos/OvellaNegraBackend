package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    List<Ticket> findByMesaId(Long mesaId);
    Optional<Ticket> findByMesaIdAndPagadoFalse(Long mesaId);

    List<Ticket> findByNumeroIsNotNullAndFechaExpedicionOrderByIdDesc(LocalDate dia);

    List<Ticket> findByNumeroIsNotNullAndFechaExpedicionBetweenOrderByFechaExpedicionAscIdAsc(LocalDate desde, LocalDate hasta);

    List<Ticket> findByTicketRectificadoIdOrderByIdAsc(Long ticketOriginalId);

    /** Completas en vigor que salieron de esas facturas. */
    List<Ticket> findByTicketOrigenIdInAndFechaAnulacionIsNull(Collection<Long> ticketIds);

    /** Última factura de un cliente: de ahí se rellenan sus datos. */
    Optional<Ticket> findFirstByClienteIdentificacionOrderByIdDesc(String identificacion);

    boolean existsByMesaId(Long mesaId);
    boolean existsBySerieAndNumero(String serie, Long numero);
}
