package com.costasruben.ovellanegra.dto;

/** Qué sigue un local de otro del mismo dueño. Sin {@code carta} ni {@code diseno} vuelve a ir por su cuenta. */
public record SeguirModeloRequest(Long modeloId, boolean carta, boolean diseno, boolean precios) {}
