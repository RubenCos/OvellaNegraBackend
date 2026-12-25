package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Rastro de cada plato anulado en una mesa: qué, cuánto, quién y por qué. La línea de la
 * comanda se resta o se borra; esto queda para el dueño y no se edita ni se borra.
 */
@Entity
@Immutable
@Table(name = "lineas_anuladas",
        indexes = @Index(name = "idx_lineas_anuladas_restaurante", columnList = "restaurante_id"))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineaAnulada {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Column(nullable = false)
    private Integer mesaNumero;

    private Long comandaId;

    private Long platoId;

    @Column(nullable = false)
    private String platoNombre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TamanoRacion tamano;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal precioUnitario;

    /** Estado de la línea al anularla: si ya estaba en cocina, el género pudo gastarse. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoLinea estadoPrevio;

    @Column(length = 120)
    private String motivo;

    private Long empleadoId;

    @Column(nullable = false, length = 60)
    private String empleadoNombre;

    @PrePersist
    private void prePersist() {
        if (fecha == null) fecha = LocalDateTime.now();
    }
}
