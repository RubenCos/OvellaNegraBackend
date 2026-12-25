package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

/**
 * Unidades de una línea cobrada que devuelve una factura rectificativa. Aparte de PagoLinea a
 * propósito: PagoLinea cuenta lo cobrado y una devolución no puede "descobrar" la línea.
 */
@Entity
@Table(name = "lineas_devueltas",
        indexes = @Index(name = "idx_lineas_devueltas_restaurante", columnList = "restaurante_id"))
public class LineaDevuelta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_rectificativo_id")
    private Ticket ticketRectificativo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "linea_id")
    private LineaComanda linea;

    @Column(nullable = false)
    private int cantidad;

    protected LineaDevuelta() {}

    public LineaDevuelta(Ticket ticketRectificativo, LineaComanda linea, int cantidad) {
        this.ticketRectificativo = ticketRectificativo;
        this.linea = linea;
        this.cantidad = cantidad;
    }

    public Ticket getTicketRectificativo() { return ticketRectificativo; }
    public LineaComanda getLinea() { return linea; }
    public int getCantidad() { return cantidad; }
}
