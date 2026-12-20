package com.costasruben.ovellanegra.dto;

/** El PIN nuevo en claro. Solo se devuelve en la respuesta que lo genera; en BD queda su bcrypt. */
public record PinGeneradoDto(String pin) {}
