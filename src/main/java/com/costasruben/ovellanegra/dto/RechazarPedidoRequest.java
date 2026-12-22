package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Size;

/** {@code motivo} es opcional y lo lee el cliente en su móvil. */
public record RechazarPedidoRequest(@Size(max = 120) String motivo) {}
