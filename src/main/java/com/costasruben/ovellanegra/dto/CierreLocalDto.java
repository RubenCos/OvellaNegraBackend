package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Un cierre Z visto por el dueño, sin su informe. */
public record CierreLocalDto(Long id, Long numero, LocalDateTime fecha, BigDecimal total, BigDecimal descuadre, String responsable) {}
