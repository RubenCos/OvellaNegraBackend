package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoMesa;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "mesas")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Mesa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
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
