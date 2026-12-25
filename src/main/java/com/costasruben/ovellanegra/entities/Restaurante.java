package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Cliente del SaaS. Con {@link Propietario}, la única entidad sin {@code @TenantId}: el resto de
 * tablas llevan {@code restaurante_id} y Hibernate las filtra por el tenant actual.
 */
@Entity
@DynamicUpdate // la carta común, el dueño y la jornada tocan la misma fila a la vez: cada uno escribe solo lo suyo
@Table(name = "restaurantes", indexes = {@Index(name = "idx_restaurantes_propietario", columnList = "propietario_id"),
        @Index(name = "idx_restaurantes_modelo", columnList = "modelo_id")})
public class Restaurante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String nombre;

    /** Identificador público usado en el QR: /api/public/{slug}/... */
    @Column(nullable = false, unique = true, length = 60)
    private String slug;

    /** Código de login del backoffice. */
    @Column(nullable = false, unique = true, length = 60)
    private String codigo;

    @Column(nullable = false)
    private String pinHash;

    @Column(nullable = false)
    private boolean inventarioHabilitado;

    @Column(nullable = false)
    private boolean activo = true;

    /** Arqueo ciego: quien cierra caja en el TPV cuenta sin ver cuánto efectivo debería haber. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean arqueoCiego;

    /** Su dueño, si lleva varios locales con un solo acceso. Null en quien entra solo con el código del local. */
    private Long propietarioId;

    /** El local del mismo dueño cuya carta o diseño sigue (CartaComunService). Null si va por su cuenta. */
    private Long modeloId;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean sigueCarta;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean sigueDiseno;

    /** Solo con {@link #sigueCarta}. Sin él, un plato nuevo llega con el precio del modelo y luego es de cada uno. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean siguePrecios;

    /** Null en los restaurantes anteriores a la 1.0.3 hasta pasar db/migracion-1.0.3.sql. */
    private LocalDateTime fechaAlta;

    private LocalDateTime suspendidoDesde;

    @Column(length = 500)
    private String motivoSuspension;

    /** Datos del emisor en sus facturas. Sin NIF no se generan registros Verifactu. */
    @Column(length = 9)
    private String nif;

    @Column(length = 120)
    private String razonSocial;

    @Column(length = 200)
    private String domicilio;

    /** Delante de la serie de sus facturas si otro local usa su NIF: L7TPV1. Una vez puesto no se quita. */
    @Column(length = 20)
    private String prefijoSerie;

    @Column(length = 300)
    private String logoUrl;

    /** Color de la marca, #RRGGBB. */
    @Column(length = 7)
    private String color;

    @Embedded
    private Diseno diseno;

    /** Las secciones de la carta y «La casa», en JSON (CartaPropiaDto). Null en quien usa las de siempre. */
    @Column(columnDefinition = "TEXT")
    private String cartaPropia;

    /** El último día para el que se preparó la carta (JornadaService). Null hasta la primera vez. */
    private LocalDate jornada;

    /** Los clientes pueden pedir con el QR de su mesa. Lo activa el dueño. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean pedidosMesa;

    /** De demostración: con datos de ejemplo y sin NIF, así que nunca registra facturas en Verifactu. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean demo;

    /** Con lo que cifran entre ellos los equipos del local. Null hasta que el primero la pide. */
    @Column(length = 44)
    private String claveRed;

    /** El dispositivo por el que se hablan sin internet, y sus direcciones en la red del local. */
    private Long puenteId;

    @Column(length = 200)
    private String puenteDirecciones;

    protected Restaurante() {}

    public Restaurante(String nombre, String slug, String codigo, String pinHash, boolean inventarioHabilitado) {
        this.nombre = nombre;
        this.slug = slug;
        this.codigo = codigo;
        this.pinHash = pinHash;
        this.inventarioHabilitado = inventarioHabilitado;
        this.fechaAlta = LocalDateTime.now();
    }

    /** Se decide en el alta y no se cambia: pasar a real es dar de alta otro, sin las ventas de prueba. */
    public void marcarDemo() {
        this.demo = true;
        this.pedidosMesa = true; // para enseñar también el pedido desde el móvil
    }

    /** Deja al restaurante sin servicio: ni login, ni tokens ya emitidos, ni carta pública. */
    public void suspender(String motivo) {
        this.activo = false;
        this.suspendidoDesde = LocalDateTime.now();
        this.motivoSuspension = motivo;
    }

    public void reactivar() {
        this.activo = true;
        this.suspendidoDesde = null;
        this.motivoSuspension = null;
    }

    public void cambiarDatosFiscales(String nif, String razonSocial, String domicilio) {
        this.nif = nif;
        this.razonSocial = razonSocial;
        this.domicilio = domicilio;
    }

    public void seguir(Long modeloId, boolean carta, boolean diseno, boolean precios) {
        this.modeloId = carta || diseno ? modeloId : null;
        this.sigueCarta = this.modeloId != null && carta;
        this.sigueDiseno = this.modeloId != null && diseno;
        this.siguePrecios = this.sigueCarta && precios;
    }

    public void numerarAparte() {
        if (prefijoSerie == null) prefijoSerie = "L" + id;
    }

    /** La serie con la que numera este local: TPV1 o, si comparte NIF con otro, L7TPV1. */
    public String serie(String base) {
        return prefijoSerie == null || base.startsWith(prefijoSerie) ? base : prefijoSerie + base;
    }

    public void cambiarMarca(String nombre, String logoUrl, String color) {
        this.nombre = nombre;
        this.logoUrl = logoUrl;
        this.color = color;
    }

    public void cambiarPuente(Long dispositivoId, String direcciones) {
        this.puenteId = dispositivoId;
        this.puenteDirecciones = direcciones;
    }

    /** Null en quien no ha elegido nada: Hibernate no crea el objeto si todas sus columnas están vacías. */
    public Diseno getDiseno() { return diseno == null ? Diseno.INICIAL : diseno; }
    public void setDiseno(Diseno diseno) { this.diseno = diseno; }
    public String getCartaPropia() { return cartaPropia; }
    public void setCartaPropia(String cartaPropia) { this.cartaPropia = cartaPropia; }
    public LocalDate getJornada() { return jornada; }
    public void setJornada(LocalDate jornada) { this.jornada = jornada; }
    public void cambiarPin(String pinHash) { this.pinHash = pinHash; }
    public boolean isPedidosMesa() { return pedidosMesa; }
    public void setPedidosMesa(boolean pedidosMesa) { this.pedidosMesa = pedidosMesa; }
    public boolean isArqueoCiego() { return arqueoCiego; }
    public void setArqueoCiego(boolean arqueoCiego) { this.arqueoCiego = arqueoCiego; }

    public String getClaveRed() { return claveRed; }
    public void setClaveRed(String claveRed) { this.claveRed = claveRed; }
    public Long getPuenteId() { return puenteId; }
    public String getPuenteDirecciones() { return puenteDirecciones; }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public String getSlug() { return slug; }
    public String getCodigo() { return codigo; }
    public String getPinHash() { return pinHash; }
    public boolean isInventarioHabilitado() { return inventarioHabilitado; }
    public void setInventarioHabilitado(boolean inventarioHabilitado) { this.inventarioHabilitado = inventarioHabilitado; }
    public boolean isActivo() { return activo; }
    public LocalDateTime getFechaAlta() { return fechaAlta; }
    public LocalDateTime getSuspendidoDesde() { return suspendidoDesde; }
    public String getMotivoSuspension() { return motivoSuspension; }
    public String getNif() { return nif; }

    public Long getModeloId() { return modeloId; }
    public boolean isSigueCarta() { return sigueCarta; }
    public boolean isSigueDiseno() { return sigueDiseno; }
    public boolean isSiguePrecios() { return siguePrecios; }

    public Long getPropietarioId() { return propietarioId; }
    public void setPropietarioId(Long propietarioId) { this.propietarioId = propietarioId; }

    public String getPrefijoSerie() { return prefijoSerie; }
    public String getRazonSocial() { return razonSocial; }
    public String getDomicilio() { return domicilio; }
    public String getLogoUrl() { return logoUrl; }
    public boolean isDemo() { return demo; }
    public String getColor() { return color; }
}
