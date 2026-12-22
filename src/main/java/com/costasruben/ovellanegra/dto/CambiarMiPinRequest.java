package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El dueño cambia su PIN demostrando que sabe el actual. */
public record CambiarMiPinRequest(@NotBlank String actual,
                                  @NotBlank @Size(min = 4, max = 20, message = "El PIN tiene entre 4 y 20 caracteres") String nuevo) {}
