package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Recibo de un cobro concreto (un Pago), pensado como la información que
 * eventualmente irá a la impresora de tickets: número, líneas cubiertas por
 * ese pago y el importe realmente cobrado.
 */
@Data
public class ReciboDto {
    private Long numero;
    /** Número del ticket al que pertenece el pago, si ya está cobrado entero. */
    private String ticketNumero;
    private String empleadoNombre;
    private LocalDateTime fecha;
    private Integer mesaNumero;
    private String metodoPago;
    private BigDecimal importe;
    private List<ReciboLineaDto> lineas;
}
