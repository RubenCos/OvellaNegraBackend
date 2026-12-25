package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoComanda;
import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Solo se escribe la columna que cambia: si cocina termina un plato justo cuando la sala pasa la cuenta a otra mesa,
 * guardar el estado no la devuelve a la mesa de antes.
 */
@Entity
@DynamicUpdate
@Table(name = "comandas",
        indexes = @Index(name = "idx_comandas_restaurante", columnList = "restaurante_id, pagada, por_recoger, fecha_hora"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Comanda {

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
    private LocalDateTime fechaHora;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoComanda estado;

    /** Notas adicionales del cliente (alergias, preferencias) */
    @Column(length = 300)
    private String notas;

    /**
     * Distingue "entregada en mesa" (estado=ENTREGADO, la pone el camarero
     * al servir) de "cobrada y cerrada" (la pone CobroService al completar
     * el pago). Sin este flag, una comanda servida pero aún no pagada
     * desaparecía del cálculo del ticket en cuanto se entregaba.
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean pagada = false;

    /**
     * Venta rápida ya cobrada con algo aún en cocina: sigue en su pantalla hasta que se recoge. En una mesa normal
     * no pasa, porque se cobra al final.
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean porRecoger = false;

    @OneToMany(mappedBy = "comanda", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<LineaComanda> lineas = new ArrayList<>();

    @PrePersist
    private void prePersist() {
        if (fechaHora == null) fechaHora = LocalDateTime.now();
        if (estado == null)    estado    = EstadoComanda.PENDIENTE;
    }
}