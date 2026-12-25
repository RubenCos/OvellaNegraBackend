package com.costasruben.ovellanegra.dto;

/** Cómo se presenta el restaurante: en el TPV, el papel, el backoffice y la carta. Logo, color y carta propia pueden faltar. */
public record MarcaDto(String nombre, String logoUrl, String color, DisenoDto diseno, CartaPropiaDto carta) {}
