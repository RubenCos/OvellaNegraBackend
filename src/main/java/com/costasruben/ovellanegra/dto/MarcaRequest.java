package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Sin {@code diseno} o sin {@code carta} se queda lo que hay: quien solo cambia el nombre no borra lo demás. */
public record MarcaRequest(
        @NotBlank(message = "indica el nombre") @Size(max = 80) String nombre,
        @Size(max = 300) String logoUrl,
        @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "es un color como #1F6B4F") String color,
        @Valid DisenoDto diseno,
        @Valid CartaPropiaDto carta) {}
