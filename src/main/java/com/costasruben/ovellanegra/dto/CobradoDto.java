package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/** Lo cobrado por forma de pago, con las devoluciones restadas. */
public record CobradoDto(BigDecimal efectivo, BigDecimal tarjeta, BigDecimal bizum, BigDecimal otros, BigDecimal total) {
    public static final CobradoDto CERO = new CobradoDto(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public CobradoDto mas(CobradoDto o) {
        return new CobradoDto(efectivo.add(o.efectivo), tarjeta.add(o.tarjeta), bizum.add(o.bizum), otros.add(o.otros), total.add(o.total));
    }
}
