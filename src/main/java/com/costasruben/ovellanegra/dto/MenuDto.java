package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;

/**
 * Menú del día: un precio y, de cada parte, los platos entre los que se elige uno. Con {@code dias} sale solo esos días
 * de la semana; vacío, se enciende a mano, y si no llega se queda como estaba.
 */
public record MenuDto(
        Long id,
        @NotBlank(message = "indica el nombre") @Size(max = 100) String nombre,
        @Size(max = 500) String descripcion,
        @NotNull @DecimalMin("0") @Digits(integer = 6, fraction = 2) BigDecimal precio,
        boolean disponible,
        @NotEmpty(message = "añade al menos un plato") List<@Valid MenuPlatoDto> platos,
        Set<DayOfWeek> dias) {}
