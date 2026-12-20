package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El motivo queda guardado para que soporte sepa por qué un restaurante no tiene servicio. */
public record SuspenderRequest(@NotBlank @Size(max = 500) String motivo) {}
