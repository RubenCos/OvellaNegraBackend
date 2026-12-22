package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.AccesoSoporte;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccesoSoporteRepository extends JpaRepository<AccesoSoporte, Long> {
    List<AccesoSoporte> findTop20ByOrderByFechaDescIdDesc();
}
