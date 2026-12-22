package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Devolución de una factura cobrada. Sin {@code lineas} se devuelve todo lo que quede. */
public record DevolucionRequest(@Valid List<LineaDevolucion> lineas,
                                @NotBlank @Pattern(regexp = "EFECTIVO|TARJETA|BIZUM") String metodoPago,
                                @Size(max = 200) String motivo) {

    public record LineaDevolucion(@NotNull Long lineaId, @NotNull @Min(1) Integer cantidad) {}
}
