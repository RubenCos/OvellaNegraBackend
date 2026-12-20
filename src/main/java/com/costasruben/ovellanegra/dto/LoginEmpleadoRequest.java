package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record LoginEmpleadoRequest(@NotNull Long empleadoId, @NotBlank String pin) {}
