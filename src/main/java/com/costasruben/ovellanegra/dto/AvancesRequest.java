package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Lo hecho en un equipo sin conexión, en el orden en que se hizo. {@code hora}, la del equipo; en el futuro no vale. */
public record AvancesRequest(LocalDateTime hora, @NotEmpty @Size(max = 200) List<@Valid AvanceLinea> cambios) {}
