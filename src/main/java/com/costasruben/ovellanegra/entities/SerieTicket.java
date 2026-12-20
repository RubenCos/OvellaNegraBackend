package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/** Último número usado en una serie de tickets (una por dispositivo, más WEB). */
@Entity
@Table(name = "series_ticket", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "serie"}))
public class SerieTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 20)
    private String serie;

    @Column(nullable = false)
    private long ultimo;

    protected SerieTicket() {}

    public SerieTicket(String serie) {
        this.serie = serie;
    }

    public String getSerie() { return serie; }
    public long getUltimo() { return ultimo; }
    public void setUltimo(long ultimo) { this.ultimo = ultimo; }
}
