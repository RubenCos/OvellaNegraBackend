package com.costasruben.ovellanegra.dto;

/**
 * Respuesta al entrar con PIN: token del turno (12 h), datos del empleado, la serie de tickets del
 * dispositivo y su último número, para que el TPV pueda seguir numerando si se queda sin conexión.
 */
public record EmpleadoSesionDto(String token, EmpleadoDto empleado, String serie, long ultimoTicket) {}
