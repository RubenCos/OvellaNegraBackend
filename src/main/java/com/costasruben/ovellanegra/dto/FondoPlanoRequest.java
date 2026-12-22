package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Size;

/** Imagen de fondo del plano de una zona; null la quita. */
public record FondoPlanoRequest(@Size(max = 300) String url) {}
