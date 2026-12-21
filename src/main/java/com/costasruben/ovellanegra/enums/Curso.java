package com.costasruben.ovellanegra.enums;

import java.util.Optional;

/** Orden en que sale un plato de cocina: lo de un curso posterior espera a que la sala lo marche. */
public enum Curso {
    PRIMERO, SEGUNDO, POSTRE;

    /** Curso por defecto de un plato de cocina según su categoría; las bebidas no tienen. */
    public static Optional<Curso> de(CategoriaPlato categoria) {
        if (categoria == null) return Optional.of(PRIMERO);
        return switch (categoria) {
            case SEGUNDO -> Optional.of(SEGUNDO);
            case POSTRE -> Optional.of(POSTRE);
            case BEBIDA -> Optional.empty();
            default -> Optional.of(PRIMERO);
        };
    }
}
