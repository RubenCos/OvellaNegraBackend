package com.costasruben.ovellanegra.dto;

/** Lo que sabe el móvil de su mesa: el número y si se puede pedir desde ella. */
public record MesaPublicaDto(Integer numero, boolean pedidos) {}
