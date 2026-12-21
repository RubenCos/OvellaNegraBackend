package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Anulación de una factura de una operación que no existió; {@code metodoPago} es cómo sale el dinero de la caja. */
public record AnularFacturaRequest(@NotBlank(message = "indica el motivo") @Size(max = 200) String motivo,
                                   @NotBlank @Pattern(regexp = "EFECTIVO|TARJETA|BIZUM") String metodoPago) {}
