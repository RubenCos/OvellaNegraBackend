package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Restaurante;

/** Uno de los establecimientos de un dueño. Suspendido ({@code activo} false) no se puede abrir ni suma. */
public record LocalPropietarioDto(Long id, String nombre, String slug, String logoUrl, String color, String nif,
                                  String razonSocial, boolean activo, int mesasAbiertas,
                                  Long modeloId, boolean sigueCarta, boolean sigueDiseno, boolean siguePrecios) {
    public static LocalPropietarioDto of(Restaurante r, int mesasAbiertas) {
        return new LocalPropietarioDto(r.getId(), r.getNombre(), r.getSlug(), r.getLogoUrl(), r.getColor(), r.getNif(),
                r.getRazonSocial(), r.isActivo(), mesasAbiertas,
                r.getModeloId(), r.isSigueCarta(), r.isSigueDiseno(), r.isSiguePrecios());
    }
}
