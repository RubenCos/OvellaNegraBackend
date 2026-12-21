package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/** Lo cobrado a un tipo de IVA: total con IVA, base imponible y cuota. */
public record IvaDto(BigDecimal tipo, BigDecimal base, BigDecimal cuota, BigDecimal total) {}
