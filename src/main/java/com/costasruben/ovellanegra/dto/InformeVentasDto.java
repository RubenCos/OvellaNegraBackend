package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Ventas entre dos días, incluidos los dos. Un día sin ventas sale a cero. */
public record InformeVentasDto(LocalDate desde, LocalDate hasta, BigDecimal base, BigDecimal cuota, BigDecimal total,
                               int ventas, List<VentasDiaDto> dias) {}
