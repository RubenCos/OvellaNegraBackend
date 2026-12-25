package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class TicketDto {
    private Long id;
    private Long mesaId;
    private Integer mesaNumero;
    private LocalDateTime fechaEmision;
    private BigDecimal subtotal;
    private BigDecimal ivaPorc;
    private BigDecimal totalConIva;
    private BigDecimal pagadoHastaAhora;
    private BigDecimal pendiente;
    private String metodoPago;
    private Boolean pagado;
    /** F2 simplificada o F1 completa. */
    private String tipoFactura;
    /** Destinatario, solo en una factura completa. */
    private ClienteDto cliente;
    /** Número de la factura (TPV1-000141, o TPV1F-000012 si es completa); null hasta que se cobra entero. */
    private String numeroCompleto;
    /** Día de expedición de la factura (el del QR); null hasta que se cobra entero. */
    private LocalDate fechaExpedicion;
    private List<LineaComandaDto> lineas;
    /** Las estaciones con pantalla en el local: solo en ellas se sabe si un plato ha salido ya. */
    private List<com.costasruben.ovellanegra.enums.Responsable> pantallas;
    /** Recibo del pago que se acaba de procesar (solo en la respuesta de pagar()). */
    private ReciboDto ultimoRecibo;
}
