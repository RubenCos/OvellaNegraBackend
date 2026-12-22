package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotNull;

/** Pasar la cuenta a otra mesa. {@code juntar}: el destino está ocupado y se quiere una sola cuenta con las dos. */
public record MoverMesaRequest(@NotNull Long destinoId, Boolean juntar) {}
