package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

/** Menú del día: un precio y, de cada parte, los platos entre los que se elige uno. */
public record MenuDto(
        Long id,
        @NotBlank(message = "indica el nombre") @Size(max = 100) String nombre,
        @Size(max = 500) String descripcion,
        @NotNull @DecimalMin("0") @Digits(integer = 6, fraction = 2) BigDecimal precio,
        boolean disponible,
        @NotEmpty(message = "añade al menos un plato") List<@Valid MenuPlatoDto> platos) {}
