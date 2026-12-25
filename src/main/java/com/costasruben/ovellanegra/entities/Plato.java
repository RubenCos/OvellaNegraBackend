package com.costasruben.ovellanegra.entities;


import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import lombok.*;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@DynamicUpdate // sin él, guardar el nombre reescribiría también las raciones que se están vendiendo
@Table(name = "platos",
        indexes = @Index(name = "idx_platos_restaurante", columnList = "restaurante_id"))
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

    /** El plato del local modelo del que este es copia (CartaComunService). Null si es propio. */
    private Long origenId;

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

    /** Lleva el sello «De la casa» en la carta. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean deLaCasa = false;

    /** Lo que hay que saber del plato: de dónde viene, quién lo hace, cuánto tarda. */
    @Column(length = 80)
    private String historia;

    /** Con qué va bien: «un ribeiro de la casa». */
    @Column(length = 60)
    private String maridaje;

    /**
     * Raciones que quedan hoy. Null = sin límite (control manual vía {@link #disponible}).
     * Bajan al vender y las cambia el encargado.
     */
    @Column(precision = 6, scale = 1)
    private BigDecimal racionesDisponibles;

    /** Las que vuelve a tener cada mañana (JornadaService). Null = no se tocan solas. */
    @Column(precision = 6, scale = 1)
    private BigDecimal racionesHabituales;

    @Column(nullable = false)
    @Builder.Default
    private Boolean permiteMediaRacion = false;

    @Column(precision = 8, scale = 2)
    private BigDecimal precioMediaRacion;

    /** Sugerencia del día: sale destacado sin dejar su categoría. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean sugerencia = false;

    /** La sugerencia dura hasta que acabe el día; si no, hasta que alguien la quite. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean sugerenciaSoloHoy = false;

    /** Solo se puede elegir dentro de un menú del día: no sale suelto ni tiene precio propio. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean soloMenu = false;

    /** En un menú del día, los días en que sale solo. Vacío = se enciende y se apaga a mano. */
    @ElementCollection
    @CollectionTable(name = "plato_dias", joinColumns = @JoinColumn(name = "plato_id"))
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "dia", length = 10)
    @BatchSize(size = 100)
    @Builder.Default
    private Set<DayOfWeek> diasMenu = new HashSet<>();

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
     * Un plato de la categoría Sugerencias que hoy no toca: queda guardado para otro día, sin salir en ningún sitio.
     * No es lo mismo que agotado, que sigue saliendo.
     */
    public boolean guardada() {
        return categoria == CategoriaPlato.SUGERENCIA && sugerenciaSoloHoy && !sugerencia;
    }

    /**
     * Pone o quita la sugerencia. Un plato de la carta solo gana o pierde el destacado; uno que es de Sugerencias
     * no tiene otro sitio donde salir, así que al quitarlo se guarda y al ponerlo vuelve con sus raciones.
     */
    public void sugerir(boolean activa, boolean soloHoy) {
        if (categoria == CategoriaPlato.SUGERENCIA) {
            if (activa && guardada() && racionesDisponibles != null) racionesDisponibles = racionesHabituales;
            if (!activa || guardada()) disponible = activa;
            sugerenciaSoloHoy = !activa || soloHoy;
        } else {
            sugerenciaSoloHoy = activa && soloHoy;
        }
        sugerencia = activa;
    }

    /** Lo que cambia solo al empezar un día. Lo demás, también lo agotado sin raciones habituales, se queda como esté. */
    public void empezarDia(DayOfWeek dia) {
        if (racionesHabituales != null && !guardada()) {
            racionesDisponibles = racionesHabituales;
            disponible = racionesHabituales.signum() > 0;
        }
        if (sugerencia && sugerenciaSoloHoy) sugerir(false, false);
        if (categoria == CategoriaPlato.MENU && !diasMenu.isEmpty()) disponible = diasMenu.contains(dia);
    }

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
