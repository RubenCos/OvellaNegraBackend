package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/** Aviso a la carta del cliente (/topic/{rid}/carta) de que un plato cambió de disponibilidad o raciones. */
public record CartaEvento(Long platoId, boolean disponible, BigDecimal racionesDisponibles) {}
