package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Restaurante;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RestauranteRepository extends JpaRepository<Restaurante, Long> {
    Optional<Restaurante> findBySlugAndActivoTrue(String slug);
    Optional<Restaurante> findByCodigoIgnoreCaseAndActivoTrue(String codigo);
    boolean existsBySlug(String slug);
    boolean existsByCodigoIgnoreCase(String codigo);

    List<Restaurante> findAllByOrderByNombreAsc();

    // Consultas nativas: no las filtra @TenantId, así que cuentan para todos los restaurantes a la vez.
    // Cada fila es [restaurante_id, valor].

    @Query(value = "SELECT restaurante_id, COUNT(*) FROM dispositivos WHERE activo GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> contarDispositivosActivos();

    @Query(value = "SELECT restaurante_id, COUNT(*) FROM empleados WHERE activo GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> contarEmpleadosActivos();

    @Query(value = "SELECT restaurante_id, MAX(fecha_hora) FROM comandas GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> ultimaComanda();
}
