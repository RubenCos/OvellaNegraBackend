package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.SerieTicket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SerieTicketRepository extends JpaRepository<SerieTicket, Long> {
    /** Bloquea la fila hasta el commit: dos cobros a la vez no pueden sacar el mismo número. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SerieTicket> findBySerie(String serie);

    /** Último número de la serie, sin bloquear (0 si aún no ha emitido ninguno). */
    @Query("select coalesce(max(s.ultimo), 0) from SerieTicket s where s.serie = :serie")
    long ultimoDe(@Param("serie") String serie);
}
