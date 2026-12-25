package com.costasruben.ovellanegra.dto;

import java.util.List;

/** El dueño que ha entrado y sus establecimientos. */
public record PropietarioDto(String nombre, String codigo, List<LocalPropietarioDto> locales) {}
