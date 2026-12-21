package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Registro Verifactu de una factura: su alta, la corrección de un alta (subsanación) o su anulación.
 * Forma una única cadena por restaurante: cada uno lleva la huella del anterior.
 * Se guarda tal cual se calculó: los campos de la huella y el XML no cambian nunca.
 */
@Entity
@Table(name = "registros_facturacion", indexes = @Index(columnList = "restaurante_id, estado"))
public class RegistroFacturacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", updatable = false)
    private Ticket ticket;

    /** Null en los registros anteriores a la 1.0.9: ALTA. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20, updatable = false)
    private OperacionRegistro operacion;

    @Column(nullable = false, length = 9, updatable = false)
    private String nifEmisor;

    @Column(nullable = false, length = 2, updatable = false)
    private String tipoFactura;

    @Column(nullable = false, length = 60, updatable = false)
    private String numSerieFactura;

    @Column(nullable = false, updatable = false)
    private LocalDate fechaExpedicion;

    /** Texto exacto usado en la huella, con huso: 2026-12-21T19:20:30+01:00. */
    @Column(nullable = false, length = 25, updatable = false)
    private String fechaHoraHusoGenRegistro;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal cuotaTotal;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal importeTotal;

    @Column(length = 64, updatable = false)
    private String huellaAnterior;

    @Column(nullable = false, length = 64, updatable = false)
    private String huella;

    /** Elemento RegistroAlta o RegistroAnulacion tal cual se envía (prefijo sum1, sin declarar el espacio de nombres). */
    @Lob
    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String xml;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private EstadoRegistro estado = EstadoRegistro.PENDIENTE;

    /** Código seguro de verificación del envío que lo aceptó. */
    @Column(length = 30)
    private String csv;

    @Column(length = 1500)
    private String error;

    @Column(nullable = false)
    private int intentos;

    private LocalDateTime fechaEnvio;

    protected RegistroFacturacion() {}

    public RegistroFacturacion(Ticket ticket, OperacionRegistro operacion, String nifEmisor, String tipoFactura, String numSerieFactura,
                               LocalDate fechaExpedicion, String fechaHoraHusoGenRegistro, BigDecimal cuotaTotal,
                               BigDecimal importeTotal, String huellaAnterior, String huella, String xml) {
        this.ticket = ticket;
        this.operacion = operacion;
        this.nifEmisor = nifEmisor;
        this.tipoFactura = tipoFactura;
        this.numSerieFactura = numSerieFactura;
        this.fechaExpedicion = fechaExpedicion;
        this.fechaHoraHusoGenRegistro = fechaHoraHusoGenRegistro;
        this.cuotaTotal = cuotaTotal;
        this.importeTotal = importeTotal;
        this.huellaAnterior = huellaAnterior;
        this.huella = huella;
        this.xml = xml;
    }

    public void resultado(EstadoRegistro estado, String csv, String error) {
        this.estado = estado;
        this.csv = csv;
        this.error = error == null ? null : error.substring(0, Math.min(error.length(), 1500));
        this.fechaEnvio = LocalDateTime.now();
    }

    /** Envío fallido sin respuesta de la AEAT: sigue PENDIENTE y se reintenta. */
    public void fallo(String error) {
        this.intentos++;
        this.error = error == null ? null : error.substring(0, Math.min(error.length(), 1500));
    }

    public Long getId() { return id; }
    public Ticket getTicket() { return ticket; }
    public OperacionRegistro getOperacion() { return operacion == null ? OperacionRegistro.ALTA : operacion; }
    public String getNifEmisor() { return nifEmisor; }
    public String getTipoFactura() { return tipoFactura; }
    public String getNumSerieFactura() { return numSerieFactura; }
    public LocalDate getFechaExpedicion() { return fechaExpedicion; }
    public String getFechaHoraHusoGenRegistro() { return fechaHoraHusoGenRegistro; }
    public BigDecimal getCuotaTotal() { return cuotaTotal; }
    public BigDecimal getImporteTotal() { return importeTotal; }
    public String getHuellaAnterior() { return huellaAnterior; }
    public String getHuella() { return huella; }
    public String getXml() { return xml; }
    public EstadoRegistro getEstado() { return estado; }
    public String getCsv() { return csv; }
    public String getError() { return error; }
    public int getIntentos() { return intentos; }
    public LocalDateTime getFechaEnvio() { return fechaEnvio; }
}
