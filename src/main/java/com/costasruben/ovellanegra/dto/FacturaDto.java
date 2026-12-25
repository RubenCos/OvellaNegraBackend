package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Factura emitida: simplificada (F2), completa (F1, o F3 si sustituye a una simplificada) o
 * rectificativa (R5 o R1, importes en negativo).
 * En la lista del día van sin {@code lineas} ni {@code rectificativas}.
 *
 * @param hora          cuándo se cobró de verdad, también si fue sin conexión; sin cobro propio (un canje), cuándo se hizo
 * @param sustituye     en una F3, el número de la simplificada a la que sustituye
 * @param sustituidaPor en una simplificada canjeada, el número de la completa que vale en su lugar
 */
public record FacturaDto(Long id, String numeroCompleto, String tipoFactura, LocalDate fechaExpedicion,
                         LocalDateTime hora, Integer mesaNumero, BigDecimal subtotal, BigDecimal ivaPorc, BigDecimal totalConIva,
                         String metodoPago, String rectifica, LocalDate rectificaFecha,
                         ClienteDto cliente, String sustituye, String sustituidaPor,
                         LocalDateTime fechaAnulacion, String motivoAnulacion, String motivoDevolucion,
                         List<LineaFactura> lineas, List<FacturaDto> rectificativas) {

    /** En una factura, lo cobrado y cuántas unidades se han devuelto ya; en una rectificativa, lo que devuelve. */
    public record LineaFactura(Long lineaId, String platoNombre, List<String> detalle, BigDecimal precioUnitario, BigDecimal precioCarta,
                               BigDecimal descuentoPorc, int cantidad, int devueltas) {}
}
