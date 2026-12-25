package com.costasruben.ovellanegra.dto;

import java.util.List;

/** Las cifras de un dueño: la suma de sus establecimientos activos y cada uno por separado. */
public record VentasLocalesDto(InformeVentasDto total, CobradoDto cobrado, List<VentasNifDto> porNif, List<VentasLocalDto> locales) {}
