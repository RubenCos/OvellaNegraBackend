package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tickets", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "serie", "numero"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mesa_id")
    private Mesa mesa;

    @Column(nullable = false)
    @Builder.Default
    private LocalDateTime fechaEmision = LocalDateTime.now();

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal;

    @Column(nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal ivaPorc = new BigDecimal("10.00");

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalConIva;

    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal pagadoHastaAhora = BigDecimal.ZERO;

    @Column(length = 20)
    private String metodoPago;

    @Column(nullable = false)
    @Builder.Default
    private Boolean pagado = false;

    /** Serie y número de la factura simplificada; se asignan al cobrarlo entero (TPV1-000141). */
    @Column(length = 20)
    private String serie;

    private Long numero;

    @Column(length = 30)
    private String numeroCompleto;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Pago> pagos = new ArrayList<>();
}