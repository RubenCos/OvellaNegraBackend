package com.costasruben.ovellanegra.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/** Copia de una opción en la línea pedida: cambiar la carta después no cambia lo que ya se pidió. */
@Embeddable
public record OpcionElegida(
        @Column(nullable = false) Long opcionId,
        @Column(nullable = false, length = 60) String nombre,
        @Column(nullable = false, precision = 8, scale = 2) BigDecimal suplemento) {}
