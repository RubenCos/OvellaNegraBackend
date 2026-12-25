package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoPedido;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Lo que un cliente pide con el QR de su mesa. No es una comanda: hasta que un camarero lo acepta no va a
 * cocina ni a la cuenta.
 */
@Entity
@Table(name = "pedidos_mesa", uniqueConstraints = @UniqueConstraint(columnNames = "clave"),
        indexes = @Index(name = "idx_pedidos_mesa_restaurante", columnList = "restaurante_id, estado, fecha"))
public class PedidoMesa {

    /** Pasado este tiempo sin que nadie lo atienda ya no se puede aceptar: el cliente habrá avisado o se habrá ido. */
    public static final Duration CADUCA = Duration.ofMinutes(45);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    /** Al azar: con ella el móvil que lo mandó, y solo él, consulta cómo va. */
    @Column(nullable = false, length = 36)
    private String clave;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mesa_id")
    private Mesa mesa;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private EstadoPedido estado = EstadoPedido.PENDIENTE;

    /** Lo pedido, en JSON, tal como entra en una comanda. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String lineas;

    /** Lo mismo como se lee en pantalla: nombres, extras y precios de cuando se pidió. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String vista;

    /** Por qué se rechazó, para decírselo al cliente. */
    @Column(length = 120)
    private String motivo;

    @Column(length = 60)
    private String atendidoPor;

    protected PedidoMesa() {}

    public PedidoMesa(String clave, Mesa mesa, String lineas, String vista) {
        this.clave = clave;
        this.mesa = mesa;
        this.lineas = lineas;
        this.vista = vista;
        this.fecha = LocalDateTime.now();
    }

    public void atender(EstadoPedido estado, String motivo, String quien) {
        this.estado = estado;
        this.motivo = motivo;
        this.atendidoPor = quien;
    }

    public EstadoPedido getEstado() {
        return estado == EstadoPedido.PENDIENTE && fecha.isBefore(LocalDateTime.now().minus(CADUCA)) ? EstadoPedido.CADUCADO : estado;
    }

    public Long getId() { return id; }
    public String getClave() { return clave; }
    public Mesa getMesa() { return mesa; }
    public LocalDateTime getFecha() { return fecha; }
    public String getLineas() { return lineas; }
    public String getVista() { return vista; }
    public void setVista(String vista) { this.vista = vista; }
    public String getMotivo() { return motivo; }
    public String getAtendidoPor() { return atendidoPor; }
}
