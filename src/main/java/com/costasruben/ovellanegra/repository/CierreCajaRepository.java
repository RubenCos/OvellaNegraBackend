package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.CierreCaja;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CierreCajaRepository extends JpaRepository<CierreCaja, Long> {

    /** Último cierre registrado — su fechaFin marca el inicio del periodo aún no cerrado. */
    Optional<CierreCaja> findTopByOrderByFechaFinDesc();

    List<CierreCaja> findByFechaFinGreaterThanEqualAndFechaFinLessThanOrderByFechaFinDesc(LocalDateTime desde, LocalDateTime hasta);

    /** Histórico de cierres, más reciente primero. */
    List<CierreCaja> findAllByOrderByFechaFinDesc();

    @Query("select coalesce(max(c.numero), 0) from CierreCaja c")
    long maxNumero();

    /**
     * Último número de Z del restaurante (0 si aún no hay ninguno). Cuenta también los cierres
     * anteriores a la 1.0.4, que no tienen número hasta pasar migracion-1.0.4.sql: son los
     * primeros del restaurante y la migración les dará del 1 en adelante, así que no chocan.
     */
    default long ultimoNumero() {
        return Math.max(maxNumero(), count());
    }
}
