package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * La portada del dueño.
 *
 * @param mismoDiaSemanaPasada el día entero de hace una semana
 * @param semana               los últimos siete días, con hoy
 * @param masVendidos          de esos siete días, por unidades
 * @param ultimoCierre         null si nunca se ha cerrado caja
 */
public record ResumenDto(VentasDiaDto hoy, VentasDiaDto mismoDiaSemanaPasada, List<VentasDiaDto> semana,
                         List<PlatoVendidoDto> masVendidos, int mesasAbiertas, UltimoCierre ultimoCierre) {

    public record UltimoCierre(Long id, Long numero, LocalDateTime fecha, BigDecimal descuadre) {}
}
