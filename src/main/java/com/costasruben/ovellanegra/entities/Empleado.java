package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.time.LocalDateTime;

/** Persona que entra en un dispositivo con su PIN. Cada cobro queda firmado con ella. */
@Entity
@Table(name = "empleados",
        indexes = @Index(name = "idx_empleados_restaurante", columnList = "restaurante_id"))
public class Empleado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 60)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RolEmpleado rol;

    @Column(nullable = false)
    private String pinHash;

    /** Color del avatar en la pantalla de entrada (#RRGGBB). */
    @Column(length = 7)
    private String color;

    @Column(nullable = false)
    private boolean activo = true;

    @Column(nullable = false)
    private int intentosFallidos;

    private LocalDateTime bloqueadoHasta;

    protected Empleado() {}

    public Empleado(String nombre, RolEmpleado rol, String pinHash, String color) {
        this.nombre = nombre;
        this.rol = rol;
        this.pinHash = pinHash;
        this.color = color;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public RolEmpleado getRol() { return rol; }
    public void setRol(RolEmpleado rol) { this.rol = rol; }
    public String getPinHash() { return pinHash; }
    public void setPinHash(String pinHash) { this.pinHash = pinHash; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public int getIntentosFallidos() { return intentosFallidos; }
    public void setIntentosFallidos(int intentosFallidos) { this.intentosFallidos = intentosFallidos; }
    public LocalDateTime getBloqueadoHasta() { return bloqueadoHasta; }
    public void setBloqueadoHasta(LocalDateTime bloqueadoHasta) { this.bloqueadoHasta = bloqueadoHasta; }
}
