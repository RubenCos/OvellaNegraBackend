package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Dueño de uno o varios restaurantes. Sin {@code @TenantId}: está por encima de ellos. No junta sus datos, que siguen
 * siendo de cada uno; solo dice en cuáles puede entrar y cuáles se suman en sus cifras.
 */
@Entity
@Table(name = "propietarios")
public class Propietario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nombre;

    /** Con el que entra. Tampoco puede ser el de un restaurante: la pantalla de entrada es la misma. */
    @Column(nullable = false, unique = true, length = 60)
    private String codigo;

    @Column(nullable = false)
    private String pinHash;

    @Column(nullable = false)
    private boolean activo = true;

    @Column(nullable = false)
    private LocalDateTime fechaAlta = LocalDateTime.now();

    protected Propietario() {}

    public Propietario(String nombre, String codigo, String pinHash) {
        this.nombre = nombre;
        this.codigo = codigo;
        this.pinHash = pinHash;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getCodigo() { return codigo; }
    public String getPinHash() { return pinHash; }
    public void cambiarPin(String pinHash) { this.pinHash = pinHash; }
    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public LocalDateTime getFechaAlta() { return fechaAlta; }
}
