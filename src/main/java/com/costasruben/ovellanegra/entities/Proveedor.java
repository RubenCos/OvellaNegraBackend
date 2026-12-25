package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/** A quién se le compra. Un ingrediente apunta al suyo con {@code Inventario.proveedorId}. */
@Entity
@Table(name = "proveedores",
        indexes = @Index(name = "idx_proveedores_restaurante", columnList = "restaurante_id"))
public class Proveedor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 100)
    private String nombre;

    /** Con quién se habla. */
    @Column(length = 100)
    private String contacto;

    @Column(length = 30)
    private String telefono;

    @Column(length = 120)
    private String correo;

    @Column(length = 500)
    private String notas;

    public void cambiar(String nombre, String contacto, String telefono, String correo, String notas) {
        this.nombre = nombre;
        this.contacto = contacto;
        this.telefono = telefono;
        this.correo = correo;
        this.notas = notas;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public String getContacto() { return contacto; }
    public String getTelefono() { return telefono; }
    public String getCorreo() { return correo; }
    public String getNotas() { return notas; }
}
