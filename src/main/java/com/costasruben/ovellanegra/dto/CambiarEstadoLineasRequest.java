package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoLinea;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Varias líneas de una comanda al mismo estado: empezar, tachar, despachar o recuperar un ticket. */
public record CambiarEstadoLineasRequest(@NotEmpty List<@NotNull Long> lineaIds, @NotNull EstadoLinea estado) {}
