package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmpleadoRequest(
        @NotBlank @Size(max = 60) String nombre,
        @NotNull RolEmpleado rol,
        @NotNull @Pattern(regexp = "\\d{4}", message = "El PIN son 4 cifras") String pin,
        @Pattern(regexp = "#[0-9A-Fa-f]{6}", message = "Color en formato #RRGGBB") String color) {}
