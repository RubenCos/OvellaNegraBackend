package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Los datos del cliente para emitir una factura completa o corregir los de una ya emitida. */
public record FacturaCompletaRequest(@NotNull(message = "faltan los datos del cliente") @Valid ClienteDto cliente) {}
