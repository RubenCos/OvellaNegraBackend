package com.costasruben.ovellanegra.dto;

import java.util.List;

public record ZonaDto(Long id, String nombre, int orden, List<MesaDto> mesas) {}
