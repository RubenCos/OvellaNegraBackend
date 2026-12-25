package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Size;

/** Lo que venga null se queda como está. */
public record PropietarioCambiosRequest(@Size(min = 1, max = 100) String nombre, Boolean activo) {}
