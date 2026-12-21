package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.TipoMovimiento;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MovimientoCajaDto(Long id, LocalDateTime fecha, TipoMovimiento tipo, BigDecimal importe,
                                String concepto, String empleado) {}
