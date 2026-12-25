package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** Un grupo de extras u opciones. Con {@code minimo} mayor que 0 hay que elegir para poder pedir el plato. {@code comun}: es de otro local. */
public record GrupoOpcionesDto(
        Long id,
        @NotBlank(message = "indica el nombre") @Size(max = 60) String nombre,
        @Min(0) @Max(20) int minimo,
        @Min(1) @Max(20) int maximo,
        boolean paraTodos,
        @Min(0) int orden,
        @NotEmpty(message = "añade al menos una opción") @Size(max = 40) List<@Valid OpcionDto> opciones,
        Boolean comun) {}
