package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Empleado;
import com.costasruben.ovellanegra.enums.RolEmpleado;

/** Nunca lleva el PIN. */
public record EmpleadoDto(Long id, String nombre, RolEmpleado rol, String color, boolean activo) {
    public static EmpleadoDto of(Empleado e) {
        return new EmpleadoDto(e.getId(), e.getNombre(), e.getRol(), e.getColor(), e.isActivo());
    }
}
