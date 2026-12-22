package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

/** Lo que llega de una vez, como en un albarán: o entra todo o no entra nada. */
public record EntradaMercanciaRequest(@NotEmpty(message = "indica qué ha llegado") @Size(max = 300) List<@Valid Entrada> lineas) {

    public record Entrada(@NotNull Long id,
                          @NotNull @DecimalMin(value = "0.001", message = "tiene que ser mayor que 0") @Digits(integer = 7, fraction = 3) BigDecimal cantidad) {}
}
