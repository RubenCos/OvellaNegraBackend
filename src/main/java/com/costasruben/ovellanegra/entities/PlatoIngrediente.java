package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;

/**
 * Relaciona un plato con los ingredientes del inventario que consume.
 * Al confirmar una comanda se descuenta {@code cantidadUsada} por ración.
 */
@Entity
@Table(name = "plato_ingredientes",
        indexes = @Index(name = "idx_plato_ingredientes_restaurante", columnList = "restaurante_id"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PlatoIngrediente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plato_id")
    private Plato plato;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inventario_id")
    private Inventario ingrediente;

    /** Cantidad del ingrediente que consume una ración de este plato */
    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal cantidadUsada;
}
