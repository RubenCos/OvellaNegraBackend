package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RegistroFacturacionRepository extends JpaRepository<RegistroFacturacion, Long> {

    /**
     * Último eslabón de la cadena del restaurante (el filtro de tenant lo pone Hibernate). Lectura con
     * bloqueo a propósito: en REPEATABLE READ una lectura normal ve la foto del inicio de la transacción
     * y no el eslabón que otro cobro acaba de confirmar, y la cadena se bifurcaría.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RegistroFacturacion> findFirstByOrderByIdDesc();

    List<RegistroFacturacion> findByEstadoOrderByIdAsc(EstadoRegistro estado, Limit limit);

    List<RegistroFacturacion> findAllByOrderByIdDesc(Limit limit);

    long countByEstado(EstadoRegistro estado);

    List<RegistroFacturacion> findByTicketIdOrderByIdAsc(Long ticketId);

    /** Rechazados o aceptados con errores, sin un registro posterior de la misma factura que los corrija. */
    @Query("""
            SELECT g FROM RegistroFacturacion g JOIN FETCH g.ticket
            WHERE g.estado IN (com.costasruben.ovellanegra.enums.EstadoRegistro.RECHAZADO,
                               com.costasruben.ovellanegra.enums.EstadoRegistro.ACEPTADO_CON_ERRORES)
              AND NOT EXISTS (SELECT 1 FROM RegistroFacturacion s WHERE s.ticket = g.ticket AND s.id > g.id)
            ORDER BY g.id""")
    List<RegistroFacturacion> porCorregir(Limit limit);

    // Nativa: no la filtra @TenantId, así el envío ve los pendientes de todos los restaurantes.
    @Query(value = "SELECT DISTINCT restaurante_id FROM registros_facturacion WHERE estado = 'PENDIENTE'", nativeQuery = true)
    List<Long> restaurantesConPendientes();
}
