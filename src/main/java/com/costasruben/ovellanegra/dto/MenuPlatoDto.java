package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.ParteMenu;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** {@code platoNombre} y {@code disponible} solo salen; al guardar se ignoran. */
public record MenuPlatoDto(
        @NotNull Long platoId,
        String platoNombre,
        @NotNull ParteMenu parte,
        @NotNull @DecimalMin("0") @Digits(integer = 6, fraction = 2) BigDecimal suplemento,
        Boolean disponible) {}
