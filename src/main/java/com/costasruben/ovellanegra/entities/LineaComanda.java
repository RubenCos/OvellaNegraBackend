package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Curso;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "lineas_comanda", indexes = @Index(name = "idx_linea_clave", columnList = "restaurante_id, clave"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LineaComanda {

    private static final BigDecimal CIEN = new BigDecimal("100");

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

    /** Lo que se cobra por unidad, IVA incluido y con el descuento ya aplicado. */
    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal precioUnitario;

    /** Precio antes del descuento; null si no lo tiene. */
    @Column(precision = 8, scale = 2)
    private BigDecimal precioCarta;

    /** Extras elegidos: su suplemento ya está sumado en el precio. */
    @ElementCollection
    @CollectionTable(name = "linea_opciones", joinColumns = @JoinColumn(name = "linea_id"))
    @BatchSize(size = 100)
    @Builder.Default
    private List<OpcionElegida> opciones = new ArrayList<>();

    /** Alergias de quien va a comer este plato. */
    @ElementCollection
    @CollectionTable(name = "linea_alergias", joinColumns = @JoinColumn(name = "linea_id"))
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "alergeno", length = 20)
    @BatchSize(size = 100)
    @Builder.Default
    private Set<Alergeno> alergias = new HashSet<>();

    /** El mismo valor en la línea de un menú del día y en las de sus platos, que van a cocina a 0 €. */
    @Column(length = 8)
    private String menuGrupo;

    /**
     * Cómo la llama el TPV que la apuntó, para hablar de ella antes de que el servidor le dé un id. La de un menú
     * acaba en #1, #2...; la de sus platos, además, en su parte. Al separar una línea se queda con ella la de siempre.
     */
    @Column(length = 60)
    private String clave;

    /** Null sin descuento; 100 es una invitación. */
    @Column(precision = 5, scale = 2)
    private BigDecimal descuentoPorc;

    @Column(length = 120)
    private String motivoDescuento;

    @Column(length = 60)
    private String descuentoPor;

    private LocalDateTime fechaDescuento;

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

    /** Curso de cocina (1º, 2º, postre); null en lo que prepara la barra. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Curso curso;

    /** En espera: cocina la ve pero no la prepara hasta que la sala marcha su curso. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean retenida = false;

    /** Cuándo llegó a cocina para prepararse (al enviarse o al marcharse); null mientras está retenida. */
    private LocalDateTime horaMarcha;

    /** El inventario de esta línea ya se descontó: una línea recuperada y vuelta a despachar no descuenta dos veces. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean stockDescontado = false;

    /** Rebaja el precio de carta en ese porcentaje; con 0 vuelve a valer el de carta. */
    public void aplicarDescuento(BigDecimal porcentaje, String motivo, String quien) {
        BigDecimal carta = precioCarta != null ? precioCarta : precioUnitario;
        boolean quitar = porcentaje.signum() == 0;
        precioUnitario = carta.multiply(CIEN.subtract(porcentaje)).divide(CIEN, 2, RoundingMode.HALF_UP);
        precioCarta = quitar ? null : carta;
        descuentoPorc = quitar ? null : porcentaje;
        motivoDescuento = quitar ? null : motivo;
        descuentoPor = quitar ? null : quien;
        fechaDescuento = quitar ? null : LocalDateTime.now();
    }

    /** La línea que se cobra de un menú del día. No va a cocina: van sus platos. */
    public boolean esMenu() {
        return plato.getCategoria() == CategoriaPlato.MENU;
    }

    /** Un plato elegido dentro de un menú: va a cocina, pero no se cobra ni se anula suelto. */
    public boolean esDeMenu() {
        return menuGrupo != null && !esMenu();
    }

    /** Lo que se lee debajo del plato: sus extras o, en un menú, los platos elegidos. */
    public List<String> detalle() {
        if (!esMenu()) return opciones.stream().map(OpcionElegida::nombre).toList();
        return comanda.getLineas().stream().filter(l -> l.esDeMenu() && menuGrupo.equals(l.menuGrupo))
                .map(l -> l.opciones.isEmpty() ? l.plato.getNombre()
                        : l.plato.getNombre() + " (" + String.join(", ", l.detalle()) + ")").toList();
    }

    /** Pasa unas unidades a otra línea igual, en el mismo punto de cocina. */
    public LineaComanda separar(int unidades) {
        cantidad -= unidades;
        return LineaComanda.builder().comanda(comanda).plato(plato).cantidad(unidades).precioUnitario(precioUnitario)
                .precioCarta(precioCarta).descuentoPorc(descuentoPorc).motivoDescuento(motivoDescuento)
                .descuentoPor(descuentoPor).fechaDescuento(fechaDescuento).observaciones(observaciones).tamano(tamano)
                .opciones(new ArrayList<>(opciones)).alergias(new HashSet<>(alergias)).menuGrupo(menuGrupo)
                .estado(estado).fechaHora(fechaHora).entregada(entregada).curso(curso).retenida(retenida)
                .horaMarcha(horaMarcha).stockDescontado(stockDescontado).build();
    }

    @PrePersist
    private void prePersist() {
        if (fechaHora == null) fechaHora = LocalDateTime.now();
        if (!Boolean.TRUE.equals(retenida) && horaMarcha == null) horaMarcha = fechaHora;
    }
}
