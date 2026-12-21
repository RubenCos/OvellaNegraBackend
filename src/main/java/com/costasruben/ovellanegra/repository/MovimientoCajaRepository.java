package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.MovimientoCaja;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface MovimientoCajaRepository extends JpaRepository<MovimientoCaja, Long> {
    /** Movimientos de un periodo de caja, con el mismo criterio de fechas que los pagos. */
    List<MovimientoCaja> findByFechaBetweenOrderByFechaAsc(LocalDateTime desde, LocalDateTime hasta);
}
