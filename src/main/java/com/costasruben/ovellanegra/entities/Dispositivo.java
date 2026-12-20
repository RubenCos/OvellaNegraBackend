package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.TipoDispositivo;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.time.LocalDateTime;

/** TPV o pantalla registrada en el restaurante. Su serie numera los tickets que cobra. */
@Entity
@Table(name = "dispositivos", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "serie"}))
public class Dispositivo {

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
    private TipoDispositivo tipo;

    @Column(nullable = false, length = 20)
    private String serie;

    @Column(nullable = false)
    private boolean activo = true;

    @Column(nullable = false)
    private LocalDateTime fechaAlta = LocalDateTime.now();

    protected Dispositivo() {}

    public Dispositivo(String nombre, TipoDispositivo tipo, String serie) {
        this.nombre = nombre;
        this.tipo = tipo;
        this.serie = serie;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public TipoDispositivo getTipo() { return tipo; }
    public String getSerie() { return serie; }
    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public LocalDateTime getFechaAlta() { return fechaAlta; }
}
