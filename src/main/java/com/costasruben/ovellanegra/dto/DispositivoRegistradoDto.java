package com.costasruben.ovellanegra.dto;

/** El token del dispositivo se guarda en el propio aparato y dura un año. */
public record DispositivoRegistradoDto(String token, DispositivoDto dispositivo, String restauranteNombre, String slug) {}
