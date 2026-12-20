package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "lineas_comanda")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LineaComanda {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "comanda_id")
    @JsonIgnoreProperties({"lineas", "hibernateLazyInitializer", "handler"})
    private Comanda comanda;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plato_id")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private Plato plato;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal precioUnitario;

    @Column(length = 200)
    private String observaciones;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private TamanoRacion tamano = TamanoRacion.ENTERA;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private EstadoLinea estado = EstadoLinea.PENDIENTE;

    /** Alta de la línea; null en líneas creadas antes de este campo. */
    private LocalDateTime fechaHora;

    /**
     * Entrega independiente por responsable: cocina y barra marcan sus propias
     * líneas sin depender de que el otro responsable haya terminado.
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean entregada = false;

    @PrePersist
    private void prePersist() {
        if (fechaHora == null) fechaHora = LocalDateTime.now();
    }
}
