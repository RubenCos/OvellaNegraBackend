package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;

/** El código de un solo uso con el que la plataforma entra en un backoffice. */
public record CodigoSoporteDto(@NotBlank String codigo) {}
