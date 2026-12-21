package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Factura emitida: simplificada (F2) o rectificativa (R5, importes en negativo).
 * En la lista del día van sin {@code lineas} ni {@code rectificativas}.
 */
public record FacturaDto(Long id, String numeroCompleto, String tipoFactura, LocalDate fechaExpedicion,
                         Integer mesaNumero, BigDecimal subtotal, BigDecimal ivaPorc, BigDecimal totalConIva,
                         String metodoPago, String rectifica, LocalDate rectificaFecha,
                         List<LineaFactura> lineas, List<FacturaDto> rectificativas) {

    /** En una F2, lo cobrado y cuántas unidades se han devuelto ya; en una R5, lo que devuelve. */
    public record LineaFactura(Long lineaId, String platoNombre, BigDecimal precioUnitario, int cantidad, int devueltas) {}
}
