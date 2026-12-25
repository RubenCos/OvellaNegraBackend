package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.time.LocalDateTime;

/** Cada vez que el operador del SaaS entra en el backoffice de un restaurante. El dueño lo ve y nadie lo borra. */
@Entity
@Table(name = "accesos_soporte",
        indexes = @Index(name = "idx_accesos_soporte_restaurante", columnList = "restaurante_id, fecha"))
public class AccesoSoporte {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, updatable = false, length = 100)
    private String usuario;

    @Column(nullable = false, updatable = false)
    private LocalDateTime fecha;

    protected AccesoSoporte() {}

    public AccesoSoporte(String usuario) {
        this.usuario = usuario;
        this.fecha = LocalDateTime.now();
    }

    public String getUsuario() { return usuario; }
    public LocalDateTime getFecha() { return fecha; }
}
