package com.costasruben.ovellanegra.entities;


import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "platos")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Plato {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private String nombre;

    @Column(length = 500)
    private String descripcion;

    /** IVA incluido: el que ve y paga el cliente. */
    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal precio;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // como ENUM de MySQL, una categoría nueva pedía un ALTER (migracion-1.0.12.sql)
    @Column(nullable = false, length = 20)
    private CategoriaPlato categoria;

    @Column(nullable = false)
    @Builder.Default
    private Boolean disponible = true;

    private String imagenUrl;

    /** Texto libre y opcional: agrupa el menú (ej. "Refrescos", "Cafés") sin depender de un enum fijo. */
    @Column(length = 60)
    private String subcategoria;

    /**
     * Raciones que quedan hoy. Null = sin límite (control manual vía {@link #disponible}).
     * Lo fija el encargado a mano cada día; no hay reinicio automático.
     */
    @Column(precision = 6, scale = 1)
    private BigDecimal racionesDisponibles;

    @Column(nullable = false)
    @Builder.Default
    private Boolean permiteMediaRacion = false;

    @Column(precision = 8, scale = 2)
    private BigDecimal precioMediaRacion;

    /** Sugerencia del día: sale destacado sin dejar su categoría. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean sugerencia = false;

    /** Sale en los accesos directos de la venta rápida: el café, la caña. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean accesoDirecto = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Responsable responsable = Responsable.COCINA;

    /** Grupos de extras propios del plato; los que son para todos no se apuntan aquí. */
    @ElementCollection
    @CollectionTable(name = "plato_grupos", joinColumns = @JoinColumn(name = "plato_id"))
    @Column(name = "grupo_id")
    @BatchSize(size = 100)
    @Builder.Default
    private Set<Long> grupoIds = new HashSet<>();

    @JsonIgnore
    @OneToMany(mappedBy = "plato", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<PlatoIngrediente> ingredientes = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plato_alergenos", joinColumns = @JoinColumn(name = "plato_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "alergeno")
    @Builder.Default
    private Set<Alergeno> alergenos = new HashSet<>();

    /**
     * Solo en INSERT: si no se asignó responsable explícitamente,
     * lo deriva de la categoría. En UPDATE nunca se toca el campo.
     */
    @PrePersist
    private void prePersist() {
        if (responsable == null) {
            responsable = (categoria == CategoriaPlato.BEBIDA)
                    ? Responsable.BARRA
                    : Responsable.COCINA;
        }
    }
}
