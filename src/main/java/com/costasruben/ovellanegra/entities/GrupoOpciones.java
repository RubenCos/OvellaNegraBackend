package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.util.ArrayList;
import java.util.List;

/** Opciones que se eligen juntas al pedir un plato: «Punto de la carne», «Salsas», «Sin…». */
@Entity
@Table(name = "grupos_opciones",
        indexes = @Index(name = "idx_grupos_opciones_restaurante", columnList = "restaurante_id"))
public class GrupoOpciones {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false, length = 60)
    private String nombre;

    /** Cuántas hay que elegir como poco: 0 si es optativo. */
    @Column(nullable = false)
    private int minimo;

    @Column(nullable = false)
    private int maximo;

    /** Se ofrece en todos los platos, sin asignarlo a cada uno. */
    @Column(nullable = false)
    private boolean paraTodos;

    @Column(nullable = false)
    private int orden;

    @OneToMany(mappedBy = "grupo", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orden, id")
    private List<Opcion> opciones = new ArrayList<>();

    /** El grupo del local modelo del que es copia. Null si es propio. */
    private Long origenId;

    public Long getId() { return id; }
    public Long getOrigenId() { return origenId; }
    public void setOrigenId(Long origenId) { this.origenId = origenId; }
    public String getNombre() { return nombre; }
    public int getMinimo() { return minimo; }
    public int getMaximo() { return maximo; }
    public boolean isParaTodos() { return paraTodos; }
    public int getOrden() { return orden; }
    public List<Opcion> getOpciones() { return opciones; }

    public void cambiar(String nombre, int minimo, int maximo, boolean paraTodos, int orden) {
        this.nombre = nombre;
        this.minimo = minimo;
        this.maximo = maximo;
        this.paraTodos = paraTodos;
        this.orden = orden;
    }
}
