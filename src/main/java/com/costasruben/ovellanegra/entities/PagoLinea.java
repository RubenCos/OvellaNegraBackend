package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

/**
 * Desglose de un Pago: qué línea de comanda y cuántas unidades cubrió.
 * Sin esto, solo se conoce el importe agregado cobrado en el Ticket y no
 * hay forma de saber qué platos concretos ya se pagaron al reabrir el
 * modal de cobro (o desde otro dispositivo).
 */
@Entity
@Table(name = "pago_lineas",
        indexes = @Index(name = "idx_pago_lineas_restaurante", columnList = "restaurante_id"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PagoLinea {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pago_id")
    private Pago pago;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "linea_id")
    private LineaComanda linea;

    @Column(nullable = false)
    private Integer cantidad;
}
