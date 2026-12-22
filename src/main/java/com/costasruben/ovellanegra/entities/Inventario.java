package com.costasruben.ovellanegra.entities;


import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "inventario", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "nombre_ingrediente"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Inventario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private String nombreIngrediente;

    /** Cantidad disponible en stock */
    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal cantidad;

    /** Unidad de medida: kg, l, unidad, etc. */
    @Column(nullable = false, length = 20)
    private String unidad;

    /** Nivel mínimo para alerta de stock bajo */
    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal stockMinimo;

    private String imagenUrl;

    /** A quién se le compra; null si no se ha dicho. */
    private Long proveedorId;
}
