package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoMesa;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "mesas", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "numero"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Mesa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private Integer numero;

    @Column(nullable = false)
    private Integer capacidad;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private EstadoMesa estado = EstadoMesa.LIBRE;

    /** Posición manual en el mapa de Cobros (% del lienzo, 0-100). Null hasta que se arrastra por primera vez. */
    private Double posX;
    private Double posY;

    @OneToMany(mappedBy = "mesa", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Comanda> comandas = new ArrayList<>();
}
