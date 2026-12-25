package com.costasruben.ovellanegra.dto;

import java.time.LocalDateTime;

/** Un TPV que perdió la conexión en este periodo de caja y no ha vuelto: puede tener cobros sin subir. */
public record DispositivoCaidoDto(String nombre, String serie, LocalDateTime desde) {}
