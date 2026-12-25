package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Lo que hace que la carta sea de este local. Sin secciones salen las de siempre (Entrantes, Primeros...). Solo cambia
 * lo que ve el cliente: el TPV y cocina siguen con la categoría de cada plato.
 */
public record CartaPropiaDto(
        @Size(max = 20, message = "caben 20 secciones") List<@NotNull @Valid SeccionCartaDto> secciones,
        @Size(max = 40) String nombreSugerencias,
        @Valid CasaDto casa) {}
