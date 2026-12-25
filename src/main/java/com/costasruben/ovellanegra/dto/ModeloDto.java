package com.costasruben.ovellanegra.dto;

import java.util.List;

/** De quién sigue la carta este local, si sigue a alguien, y quiénes siguen la suya. */
public record ModeloDto(String modelo, boolean carta, boolean diseno, boolean precios, List<String> seguidores) {}
