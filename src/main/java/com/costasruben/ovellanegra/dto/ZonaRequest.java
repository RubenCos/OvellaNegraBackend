package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ZonaRequest(@NotBlank @Size(max = 60) String nombre, @Min(0) Integer orden) {}
