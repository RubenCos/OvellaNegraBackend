package com.costasruben.ovellanegra.dto;

/** Una factura y el establecimiento que la emitió. */
public record FacturaLocalDto(Long localId, String local, FacturaDto factura) {}
