package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.ParteMenu;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

/** Un plato que se puede elegir en un menú del día. El menú es a su vez un plato de la categoría MENU. */
@Entity
@Table(name = "menu_platos",
        indexes = @Index(name = "idx_menu_platos_restaurante", columnList = "restaurante_id"))
public class MenuPlato {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "menu_id")
    private Plato menu;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plato_id")
    private Plato plato;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ParteMenu parte;

    /** Lo que suma al precio del menú si se elige este plato. */
    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal suplemento;

    protected MenuPlato() {}

    public MenuPlato(Plato menu, Plato plato, ParteMenu parte, BigDecimal suplemento) {
        this.menu = menu;
        this.plato = plato;
        this.parte = parte;
        this.suplemento = suplemento;
    }

    public Plato getMenu() { return menu; }
    public Plato getPlato() { return plato; }
    public ParteMenu getParte() { return parte; }
    public BigDecimal getSuplemento() { return suplemento; }
}
