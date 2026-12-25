package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.TipoMovimiento;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Efectivo que entra o sale de la caja sin ser un cobro: pago a un proveedor, propinas, cambio...
 * No se edita ni se borra: un error se corrige con el movimiento contrario, y así queda rastro.
 */
@Entity
@Immutable
@Table(name = "movimientos_caja",
        indexes = @Index(name = "idx_movimientos_caja_restaurante", columnList = "restaurante_id, fecha"))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MovimientoCaja {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoMovimiento tipo;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal importe;

    @Column(nullable = false, length = 120)
    private String concepto;

    private Long empleadoId;

    /** Quién lo anotó: el empleado del TPV o «Administración» desde el backoffice. */
    @Column(nullable = false, length = 60)
    private String empleadoNombre;

    @PrePersist
    private void prePersist() {
        if (fecha == null) fecha = LocalDateTime.now();
    }
}
