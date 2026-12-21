package com.costasruben.ovellanegra.repository;

import org.springframework.data.repository.query.Param;

import org.springframework.data.jpa.repository.Query;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MesaRepository extends JpaRepository<Mesa, Long> {
    Optional<Mesa> findByNumero(Integer numero);
    List<Mesa> findByEstado(EstadoMesa estado);
    List<Mesa> findByZonaIdOrderByNumeroAsc(Long zonaId);
    boolean existsByZonaId(Long zonaId);

    /** Mesas ocupadas o pendientes de cobro, con su zona, por número. */
    @Query("select m from Mesa m left join fetch m.zona where m.estado <> :libre order by m.numero")
    List<Mesa> findAbiertas(@Param("libre") EstadoMesa libre);
}
