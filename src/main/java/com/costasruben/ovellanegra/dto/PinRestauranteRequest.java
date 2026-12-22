package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El PIN que elige el operador para el restaurante. */
public record PinRestauranteRequest(@NotBlank @Size(min = 4, max = 20, message = "El PIN tiene entre 4 y 20 caracteres") String pin) {}
