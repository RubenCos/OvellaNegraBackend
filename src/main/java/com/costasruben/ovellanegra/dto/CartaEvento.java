package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/**
 * Aviso por /topic/{rid}/carta de que un plato cambió de disponibilidad o raciones. Sin {@code platoId} ha cambiado
 * algo más (precios, sugerencias, menús) y hay que volver a pedir la carta.
 */
public record CartaEvento(Long platoId, boolean disponible, BigDecimal racionesDisponibles) {}
