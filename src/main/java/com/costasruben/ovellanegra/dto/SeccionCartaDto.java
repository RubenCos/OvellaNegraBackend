package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstiloPlatos;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Una sección de la carta con el nombre que le pone el local. Sin {@code estilo}, sus platos se enseñan como el resto.
 * El {@code id} lo pone la web y acaba en un enlace (#s-id): solo letras y números.
 */
public record SeccionCartaDto(
        @NotNull @Pattern(regexp = "[a-z0-9]{1,20}", message = "solo letras y números") String id,
        @NotBlank(message = "ponle un nombre a cada sección") @Size(max = 40) String nombre,
        @Size(max = 120) String nota,
        EstiloPlatos estilo,
        @NotNull @Size(max = 300) List<@NotNull Long> platoIds) {}
