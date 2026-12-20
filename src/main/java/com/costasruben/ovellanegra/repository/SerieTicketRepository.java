package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.SerieTicket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface SerieTicketRepository extends JpaRepository<SerieTicket, Long> {
    /** Bloquea la fila hasta el commit: dos cobros a la vez no pueden sacar el mismo número. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SerieTicket> findBySerie(String serie);
}
