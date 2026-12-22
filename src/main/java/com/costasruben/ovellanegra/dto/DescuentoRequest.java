package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * Descuento sobre lo que queda por cobrar de una mesa: 100 es una invitación y 0 quita el que hubiera.
 *
 * @param lineaId  solo esa línea; sin él, todas las de la mesa
 * @param cantidad cuántas unidades de la línea; sin ella, todas las que estén sin cobrar
 */
public record DescuentoRequest(
        Long lineaId,
        @Min(1) Integer cantidad,
        @NotNull @DecimalMin(value = "0", message = "va de 0 a 100") @DecimalMax(value = "100", message = "va de 0 a 100")
        @Digits(integer = 3, fraction = 2) BigDecimal porcentaje,
        @Size(max = 120) String motivo) {}
