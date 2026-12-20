package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Restaurante;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RestauranteRepository extends JpaRepository<Restaurante, Long> {
    Optional<Restaurante> findBySlugAndActivoTrue(String slug);
    Optional<Restaurante> findByCodigoIgnoreCaseAndActivoTrue(String codigo);
    boolean existsBySlug(String slug);
    boolean existsByCodigoIgnoreCase(String codigo);
}
