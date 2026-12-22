package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface PlatoRepository extends JpaRepository<Plato, Long> {
    List<Plato> findByCategoria(CategoriaPlato categoria);

    /** Los que cambian solos al empezar el día. */
    @Query("SELECT p.id FROM Plato p WHERE p.racionesHabituales IS NOT NULL OR (p.sugerencia = true AND p.sugerenciaSoloHoy = true) OR p.diasMenu IS NOT EMPTY")
    Set<Long> idsQueCambianDeDia();

    /** Con la fila bloqueada: las raciones pueden estar bajando a la vez por una venta. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Plato p WHERE p.id = :id")
    Optional<Plato> bloquear(@Param("id") Long id);

    @Query("SELECT p FROM Plato p WHERE :grupoId MEMBER OF p.grupoIds")
    List<Plato> conGrupo(@Param("grupoId") Long grupoId);

    // JOIN FETCH sobre `alergenos` (@ElementCollection EAGER): sin esto, Hibernate
    // dispara una query extra por plato para cargar sus alergenos (N+1), que contra
    // la BD remota de Railway se nota mucho al listar todos los platos.
    @Query("SELECT DISTINCT p FROM Plato p LEFT JOIN FETCH p.alergenos")
    List<Plato> findAllConAlergenos();

    @Query("SELECT DISTINCT p FROM Plato p LEFT JOIN FETCH p.alergenos WHERE p.disponible = true")
    List<Plato> findByDisponibleTrueConAlergenos();

    @Query("SELECT DISTINCT p FROM Plato p LEFT JOIN FETCH p.alergenos WHERE p.categoria = :categoria AND p.disponible = true")
    List<Plato> findByCategoriaAndDisponibleTrueConAlergenos(@Param("categoria") CategoriaPlato categoria);
}