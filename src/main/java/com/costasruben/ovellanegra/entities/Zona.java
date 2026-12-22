package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/** Parte del local con su propio plano de mesas (salón, terraza...). */
@Entity
@Table(name = "zonas", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "nombre"}))
public class Zona {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 60)
    private String nombre;

    @Column(nullable = false)
    private int orden;

    /** Imagen del local que se ve debajo de las mesas. */
    @Column(length = 300)
    private String fondoUrl;

    protected Zona() {}

    public Zona(String nombre, int orden) {
        this.nombre = nombre;
        this.orden = orden;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public int getOrden() { return orden; }
    public void setOrden(int orden) { this.orden = orden; }
    public String getFondoUrl() { return fondoUrl; }
    public void setFondoUrl(String fondoUrl) { this.fondoUrl = fondoUrl; }
}
