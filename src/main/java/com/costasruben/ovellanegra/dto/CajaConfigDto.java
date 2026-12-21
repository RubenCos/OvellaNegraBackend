package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotNull;

/** Ajustes de caja del restaurante. Con arqueo ciego, quien cuenta en el TPV no ve cuánto efectivo debería haber. */
public record CajaConfigDto(@NotNull Boolean arqueoCiego) {}
