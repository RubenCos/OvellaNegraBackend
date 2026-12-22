package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.GrupoOpciones;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface GrupoOpcionesRepository extends JpaRepository<GrupoOpciones, Long> {

    @Query("SELECT DISTINCT g FROM GrupoOpciones g LEFT JOIN FETCH g.opciones ORDER BY g.orden, g.id")
    List<GrupoOpciones> todos();
}
