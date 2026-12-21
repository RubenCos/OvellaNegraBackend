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
    /** Número de la factura simplificada (TPV1-000141); null hasta que se cobra entero. */
    private String numeroCompleto;
    /** Día de expedición de la factura (el del QR); null hasta que se cobra entero. */
    private LocalDate fechaExpedicion;
    private List<LineaComandaDto> lineas;
    /** Recibo del pago que se acaba de procesar (solo en la respuesta de pagar()). */
    private ReciboDto ultimoRecibo;
}
