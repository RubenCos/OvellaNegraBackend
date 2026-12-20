package com.costasruben.ovellanegra.dto;

/** Respuesta al entrar con PIN: token del turno (12 h) y datos del empleado. */
public record EmpleadoSesionDto(String token, EmpleadoDto empleado, String serie) {}
