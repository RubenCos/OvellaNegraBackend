package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.TipoMovimiento;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Alta de un movimiento de efectivo. El importe siempre es positivo: el tipo dice si entra o sale. */
public record MovimientoCajaRequest(
        @NotNull TipoMovimiento tipo,
        @NotNull @DecimalMin(value = "0.01", message = "El importe tiene que ser mayor que 0") BigDecimal importe,
        @NotBlank(message = "Indica el concepto") @Size(max = 120) String concepto) {}
