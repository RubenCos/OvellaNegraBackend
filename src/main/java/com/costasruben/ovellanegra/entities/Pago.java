package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "pagos",
        indexes = @Index(name = "idx_pagos_restaurante", columnList = "restaurante_id, fecha"))
public class Pago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id")
    private Ticket ticket;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal importe;

    @Column(length = 20)
    private String metodoPago;

    /**
     * Cuándo llegó al servidor. Es la que cuenta para la caja: un cobro hecho sin conexión
     * que se sube después de un Z entra en la caja abierta en vez de perderse.
     */
    @Column(nullable = false)
    private LocalDateTime fecha;

    /** Cuándo se cobró de verdad, si fue en un TPV sin conexión (null si se cobró en línea). */
    private LocalDateTime fechaCliente;

    /** Quién cobró y desde qué dispositivo (null si fue desde el backoffice o antes de existir empleados). */
    private Long empleadoId;

    @Column(length = 60)
    private String empleadoNombre;

    @Column(length = 20)
    private String dispositivoSerie;

    @PrePersist
    private void prePersist() {
        if (fecha == null) fecha = LocalDateTime.now();
    }
}
