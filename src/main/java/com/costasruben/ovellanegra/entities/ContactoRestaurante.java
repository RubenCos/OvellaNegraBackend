package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/** Con quién habla el operador del SaaS en cada restaurante. Solo lo ve la plataforma. */
@Entity
@Table(name = "contactos_restaurante",
        indexes = @Index(name = "idx_contactos_restaurante_restaurante", columnList = "restaurante_id"))
public class ContactoRestaurante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(length = 60)
    private String cargo;

    @Column(length = 30)
    private String telefono;

    @Column(length = 120)
    private String correo;

    @Column(length = 500)
    private String notas;

    public void cambiar(String nombre, String cargo, String telefono, String correo, String notas) {
        this.nombre = nombre;
        this.cargo = cargo;
        this.telefono = telefono;
        this.correo = correo;
        this.notas = notas;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public String getCargo() { return cargo; }
    public String getTelefono() { return telefono; }
    public String getCorreo() { return correo; }
    public String getNotas() { return notas; }
}
