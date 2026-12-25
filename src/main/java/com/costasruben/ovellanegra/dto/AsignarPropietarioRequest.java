package com.costasruben.ovellanegra.dto;

/** {@code propietarioId} null: el local deja de tener dueño y se entra solo con su código. */
public record AsignarPropietarioRequest(Long propietarioId) {}
