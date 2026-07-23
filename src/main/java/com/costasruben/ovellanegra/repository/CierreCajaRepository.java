package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.CierreCaja;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CierreCajaRepository extends JpaRepository<CierreCaja, Long> {

    /** Último cierre registrado — su fechaFin marca el inicio del periodo aún no cerrado. */
    Optional<CierreCaja> findTopByOrderByFechaFinDesc();

    /** Histórico de cierres, más reciente primero. */
    List<CierreCaja> findAllByOrderByFechaFinDesc();
}
