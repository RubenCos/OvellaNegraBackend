package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cuántas unidades de la línea se anulan y por qué (obligatorio si cocina ya la había empezado). */
public record AnularLineaRequest(@NotNull @Min(1) Integer cantidad, @Size(max = 120) String motivo) {}
