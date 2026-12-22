package com.costasruben.ovellanegra.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Los precios llevan el IVA incluido: la base sale del total, y la cuota es lo que queda. */
public final class Iva {

    private static final BigDecimal CIEN = new BigDecimal("100");

    private Iva() {}

    public static BigDecimal base(BigDecimal totalConIva, BigDecimal ivaPorc) {
        return totalConIva.multiply(CIEN).divide(CIEN.add(ivaPorc), 2, RoundingMode.HALF_UP);
    }
}
