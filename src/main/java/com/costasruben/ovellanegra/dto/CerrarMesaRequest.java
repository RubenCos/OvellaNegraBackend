package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Min;

/** Cierre de una mesa sin nada por cobrar. {@code numeroTicket} es el que propone el TPV, por si hay factura. */
public record CerrarMesaRequest(@Min(1) Long numeroTicket) {}
