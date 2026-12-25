package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;

@Entity
@Table(name = "opciones",
        indexes = @Index(name = "idx_opciones_restaurante", columnList = "restaurante_id"))
public class Opcion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grupo_id")
    private GrupoOpciones grupo;

    @Column(nullable = false, length = 60)
    private String nombre;

    /** Lo que suma al precio del plato, IVA incluido. */
    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal suplemento;

    @Column(nullable = false)
    private boolean disponible;

    @Column(nullable = false)
    private int orden;

    /** La opción del local modelo de la que es copia. Null si es propia. */
    private Long origenId;

    protected Opcion() {}

    public Opcion(GrupoOpciones grupo) { this.grupo = grupo; }

    public Long getId() { return id; }
    public Long getOrigenId() { return origenId; }
    public void setOrigenId(Long origenId) { this.origenId = origenId; }
    public GrupoOpciones getGrupo() { return grupo; }
    public String getNombre() { return nombre; }
    public BigDecimal getSuplemento() { return suplemento; }
    public boolean isDisponible() { return disponible; }
    public int getOrden() { return orden; }

    public void cambiar(String nombre, BigDecimal suplemento, boolean disponible, int orden) {
        this.nombre = nombre;
        this.suplemento = suplemento;
        this.disponible = disponible;
        this.orden = orden;
    }
}
