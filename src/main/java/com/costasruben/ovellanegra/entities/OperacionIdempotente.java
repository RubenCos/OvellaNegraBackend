package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.time.LocalDateTime;

/**
 * Respuesta guardada de un POST con cabecera Idempotency-Key. Mientras status es
 * null la petición está en curso; después se devuelve tal cual a cada reintento.
 */
@Entity
@Table(name = "operaciones_idempotentes", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "clave"}))
public class OperacionIdempotente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 100)
    private String clave;

    @Column(nullable = false, length = 200)
    private String ruta;

    private Integer status;

    @Column(length = 100)
    private String contentType;

    @Lob
    @Column(columnDefinition = "MEDIUMTEXT")
    private String cuerpo;

    @Column(nullable = false)
    private LocalDateTime fecha = LocalDateTime.now();

    protected OperacionIdempotente() {}

    public OperacionIdempotente(String clave, String ruta) {
        this.clave = clave;
        this.ruta = ruta;
    }

    public Long getId() { return id; }
    public String getClave() { return clave; }
    public String getRuta() { return ruta; }
    public Integer getStatus() { return status; }
    public String getContentType() { return contentType; }
    public String getCuerpo() { return cuerpo; }

    public void completar(int status, String contentType, String cuerpo) {
        this.status = status;
        this.contentType = contentType;
        this.cuerpo = cuerpo;
    }
}
