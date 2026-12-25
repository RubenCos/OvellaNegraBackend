package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/** Lo vendido con un NIF, que es como se declara el IVA. {@code nif} null: locales sin datos fiscales. */
public record VentasNifDto(String nif, String razonSocial, BigDecimal base, BigDecimal cuota, BigDecimal total, int ventas) {}
