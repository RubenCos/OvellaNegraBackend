package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record OpcionDto(
        Long id,
        @NotBlank(message = "indica el nombre de cada opción") @Size(max = 60) String nombre,
        @NotNull @DecimalMin(value = "0", message = "no puede ser negativo") @Digits(integer = 6, fraction = 2) BigDecimal suplemento,
        boolean disponible) {}
