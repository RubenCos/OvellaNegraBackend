package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CambiarPinRequest(@NotNull @Pattern(regexp = "\\d{4}", message = "El PIN son 4 cifras") String pin) {}
