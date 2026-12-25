package com.costasruben.ovellanegra.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;

import com.costasruben.ovellanegra.entities.Restaurante;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RestauranteRepository extends JpaRepository<Restaurante, Long> {
    Optional<Restaurante> findBySlugAndActivoTrue(String slug);
    Optional<Restaurante> findByCodigoIgnoreCaseAndActivoTrue(String codigo);
    boolean existsBySlug(String slug);
    boolean existsByCodigoIgnoreCase(String codigo);

    List<Restaurante> findAllByOrderByNombreAsc();
    List<Restaurante> findByPropietarioIdOrderByNombreAsc(Long propietarioId);
    List<Restaurante> findByModeloIdOrderByNombreAsc(Long modeloId);
    List<Restaurante> findByModeloIdIsNotNull();
    boolean existsByIdAndPropietarioId(Long id, Long propietarioId);

    @Query("select count(p) > 0 from Propietario p where lower(p.codigo) = lower(:codigo)")
    boolean esCodigoDePropietario(@Param("codigo") String codigo);

    /** Los que aún no han empezado ese día, o nunca lo han hecho. */
    @Query("select r.id from Restaurante r where r.jornada is null or r.jornada < :dia")
    List<Long> conJornadaAnteriorA(@Param("dia") LocalDate dia);

    boolean existsByNifAndPrefijoSerieIsNullAndIdNot(String nif, Long id);

    // Consultas nativas: no las filtra @TenantId, así que cuentan para todos los restaurantes a la vez.
    // Cada fila es [restaurante_id, valor].

    @Query(value = "SELECT restaurante_id, COUNT(*) FROM dispositivos WHERE activo GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> contarDispositivosActivos();

    @Query(value = "SELECT restaurante_id, COUNT(*) FROM empleados WHERE activo GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> contarEmpleadosActivos();

    @Query(value = "SELECT restaurante_id, MAX(fecha_hora) FROM comandas GROUP BY restaurante_id", nativeQuery = true)
    List<Object[]> ultimaComanda();

    /** Facturas sin prefijo que otro local registró con ese NIF, aunque ahora tenga otro. */
    @Query(value = "SELECT COUNT(*) FROM registros_facturacion WHERE nif_emisor = :nif AND restaurante_id <> :id"
            + " AND num_serie_factura NOT LIKE 'L%'", nativeQuery = true)
    long facturasDeOtroCon(@Param("nif") String nif, @Param("id") Long id);

    /**
     * Bloquea la fila del restaurante hasta el commit. Lo usa el cierre de caja: dos cierres
     * a la vez no pueden coger el mismo periodo ni el mismo número de Z.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Restaurante r where r.id = :id")
    Optional<Restaurante> bloquear(@Param("id") Long id);
}
