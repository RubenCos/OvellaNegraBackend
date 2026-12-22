package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Lo facturado un día, ya sin las devoluciones. {@code ventas}: cuántas facturas de venta. */
public record VentasDiaDto(LocalDate dia, BigDecimal base, BigDecimal cuota, BigDecimal total, int ventas) {}
