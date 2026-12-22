package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.LineaComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface LineaComandaRepository extends JpaRepository<LineaComanda, Long> {

    List<LineaComanda> findByComandaId(Long comandaId);

    boolean existsByPlatoId(Long platoId);

    /** La mesa de una línea, sin cargarla: hay que bloquear la mesa antes de leer cómo está. */
    @Query("SELECT l.comanda.mesa.id FROM LineaComanda l WHERE (:clave IS NOT NULL AND l.clave = :clave) OR l.id = :id")
    List<Long> mesaDe(@Param("clave") String clave, @Param("id") Long id);

    List<LineaComanda> findByClave(String clave);

    /**
     * Comprueba si todas las líneas de una comanda están en un estado dado.
     * Usado para derivar automáticamente el estado global de la comanda.
     */
    @Query("""
        SELECT COUNT(l) = 0 FROM LineaComanda l
        WHERE l.comanda.id = :comandaId
        AND l.estado != :estado
        """)
    boolean allLineasInEstado(@Param("comandaId") Long comandaId,
                              @Param("estado") EstadoLinea estado);

    /** Lo rebajado en el periodo: el precio de carta menos lo que se cobra. */
    @Query("""
        SELECT COALESCE(SUM((l.precioCarta - l.precioUnitario) * l.cantidad), 0) FROM LineaComanda l
        WHERE l.descuentoPorc IS NOT NULL AND l.fechaDescuento BETWEEN :desde AND :hasta
        """)
    BigDecimal sumaDescuentos(@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta);

    /**
     * Comprueba si al menos una línea tiene el estado dado.
     */
    @Query("""
        SELECT COUNT(l) > 0 FROM LineaComanda l
        WHERE l.comanda.id = :comandaId
        AND l.estado = :estado
        """)
    boolean anyLineaInEstado(@Param("comandaId") Long comandaId,
                             @Param("estado") EstadoLinea estado);
}
