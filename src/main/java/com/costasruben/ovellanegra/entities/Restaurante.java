package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;

/**
 * Cliente del SaaS. Es la única entidad sin {@code @TenantId}: el resto de
 * tablas llevan {@code restaurante_id} y Hibernate las filtra por el tenant actual.
 */
@Entity
@Table(name = "restaurantes")
public class Restaurante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String nombre;

    /** Identificador público usado en el QR: /api/public/{slug}/... */
    @Column(nullable = false, unique = true, length = 60)
    private String slug;

    /** Código de login del backoffice. */
    @Column(nullable = false, unique = true, length = 60)
    private String codigo;

    @Column(nullable = false)
    private String pinHash;

    @Column(nullable = false)
    private boolean inventarioHabilitado;

    @Column(nullable = false)
    private boolean activo = true;

    protected Restaurante() {}

    public Restaurante(String nombre, String slug, String codigo, String pinHash, boolean inventarioHabilitado) {
        this.nombre = nombre;
        this.slug = slug;
        this.codigo = codigo;
        this.pinHash = pinHash;
        this.inventarioHabilitado = inventarioHabilitado;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public String getSlug() { return slug; }
    public String getCodigo() { return codigo; }
    public String getPinHash() { return pinHash; }
    public boolean isInventarioHabilitado() { return inventarioHabilitado; }
    public void setInventarioHabilitado(boolean inventarioHabilitado) { this.inventarioHabilitado = inventarioHabilitado; }
    public boolean isActivo() { return activo; }
}
