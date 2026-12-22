package com.costasruben.ovellanegra.dto;

import java.util.Set;

/** {@code quitar}: posiciones de las líneas que el camarero deja fuera (agotado, un error del cliente). */
public record AceptarPedidoRequest(Set<Integer> quitar) {}
