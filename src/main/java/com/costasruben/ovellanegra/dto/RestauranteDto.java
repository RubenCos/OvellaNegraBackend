package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Restaurante;

public record RestauranteDto(Long id, String nombre, String slug, String codigo, boolean inventarioHabilitado) {
    public static RestauranteDto of(Restaurante r) {
        return new RestauranteDto(r.getId(), r.getNombre(), r.getSlug(), r.getCodigo(), r.isInventarioHabilitado());
    }
}
