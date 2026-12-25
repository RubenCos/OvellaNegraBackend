package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CrearPropietarioRequest(@NotBlank @Size(max = 100) String nombre, @NotBlank @Size(max = 60) String codigo,
                                      @NotBlank @Size(min = 6, max = 20, message = "El PIN de un dueño tiene entre 6 y 20 caracteres") String pin) {}
