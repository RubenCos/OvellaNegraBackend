package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoMesa;

/** Aviso a los TPV (/topic/{rid}/sala) de que una mesa cambió de estado. */
public record MesaEvento(Long id, Integer numero, Long zonaId, EstadoMesa estado) {}
