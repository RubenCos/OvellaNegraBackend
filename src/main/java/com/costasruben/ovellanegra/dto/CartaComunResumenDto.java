package com.costasruben.ovellanegra.dto;

import java.util.List;

/**
 * Lo que pasaría al seguir la carta de otro local, antes de hacerlo.
 *
 * @param coinciden        platos que ya están en los dos con el mismo nombre: pasan a ser el del modelo
 * @param nuevos           los que llegarían
 * @param soloAqui         los propios, que se quedan como están
 * @param preciosDistintos cuántos de los que coinciden cambiarían de precio si también se siguen los precios
 */
public record CartaComunResumenDto(List<String> coinciden, List<String> nuevos, List<String> soloAqui, int preciosDistintos) {}
