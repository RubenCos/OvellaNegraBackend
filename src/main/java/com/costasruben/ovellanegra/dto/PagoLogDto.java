package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Línea del log de caja: un pago individual. Deliberadamente sin líneas de
 * comanda — el detalle se pide bajo demanda vía GET /api/cobro/recibos/{id}.
 */
@Data
public class PagoLogDto {
    private Long id;
    /** Cuándo se cobró: la hora del TPV si fue sin conexión. */
    private LocalDateTime fecha;
    /** Se cobró en un TPV sin conexión y se subió después. */
    private boolean sinConexion;
    private Integer mesaNumero;
    private Long ticketId;
    private String metodoPago;
    private BigDecimal importe;
}
