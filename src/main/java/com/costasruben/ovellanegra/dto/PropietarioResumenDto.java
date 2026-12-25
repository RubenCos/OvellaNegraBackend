package com.costasruben.ovellanegra.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Un dueño visto desde la plataforma. */
public record PropietarioResumenDto(Long id, String nombre, String codigo, boolean activo, LocalDateTime fechaAlta,
                                    List<LocalElegibleDto> locales) {}
