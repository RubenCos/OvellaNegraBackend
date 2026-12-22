package com.costasruben.ovellanegra.enums;

/** Pedido hecho desde el móvil en la mesa. CADUCADO no se guarda: es uno pendiente que nadie atendió a tiempo. */
public enum EstadoPedido {
    PENDIENTE, ACEPTADO, RECHAZADO, CADUCADO
}
