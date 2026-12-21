package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoMesa;

/** Mesa que sigue ocupada o pendiente de cobro: conviene revisarla antes de cerrar caja. */
public record MesaAbiertaDto(Integer numero, String zona, EstadoMesa estado) {}
