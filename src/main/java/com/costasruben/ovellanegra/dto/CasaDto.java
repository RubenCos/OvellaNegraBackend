package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Size;

/** «La casa»: lo que el local cuenta de sí mismo al final de la carta. Todo es opcional. */
public record CasaDto(
        @Size(max = 40) String titulo,
        @Size(max = 600) String texto,
        @Size(max = 40) String firma,
        @Size(max = 300) String fotoUrl,
        @Size(max = 160) String horario,
        @Size(max = 120) String direccion) {}
