package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotNull;

/** Si los clientes pueden pedir desde la mesa con el QR. */
public record PedidosConfigDto(@NotNull Boolean activo) {}
