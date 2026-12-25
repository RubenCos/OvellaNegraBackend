package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Más largo que el de un local: con él se entra en todos. */
public record PinPropietarioRequest(@NotBlank @Size(min = 6, max = 20, message = "El PIN de un dueño tiene entre 6 y 20 caracteres") String pin) {}
