package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Propietario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PropietarioRepository extends JpaRepository<Propietario, Long> {
    Optional<Propietario> findByCodigoIgnoreCaseAndActivoTrue(String codigo);
    boolean existsByCodigoIgnoreCase(String codigo);
    List<Propietario> findAllByOrderByNombreAsc();
}
