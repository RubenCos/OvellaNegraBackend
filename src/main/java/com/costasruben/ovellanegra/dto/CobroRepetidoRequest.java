package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Un cobro hecho sin conexión, con su factura ya impresa, de una mesa que otro TPV cobró antes. {@code importe} es lo que
 * se cobró y se devuelve; {@code total}, el de la factura, si había algo pagado antes.
 */
public record CobroRepetidoRequest(@NotNull Integer mesaNumero, @NotNull @DecimalMin("0.01") BigDecimal importe,
                                   @DecimalMin("0.01") BigDecimal total,
                                   @NotBlank @Pattern(regexp = "EFECTIVO|TARJETA|BIZUM") String metodoPago,
                                   @NotNull @Min(1) Long numeroTicket, LocalDateTime fechaHoraCliente) {}
