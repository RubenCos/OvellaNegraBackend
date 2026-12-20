package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cambios parciales: los campos null no se tocan. */
public record EmpleadoCambiosRequest(
        @Size(min = 1, max = 60) String nombre,
        RolEmpleado rol,
        @Pattern(regexp = "#[0-9A-Fa-f]{6}", message = "Color en formato #RRGGBB") String color,
        Boolean activo) {}
