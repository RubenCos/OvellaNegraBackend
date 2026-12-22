package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.enums.FormaMesa;
import jakarta.validation.constraints.*;

/** Una mesa del plano de una zona. Sin id se crea; con id se actualiza (y se mueve a esta zona si estaba en otra). */
public record MesaPlanoRequest(
        Long id,
        @NotNull @Min(1) @Max(value = Mesa.PRIMERA_BARRA - 1, message = "el número de mesa es demasiado alto") Integer numero,
        @NotNull @Min(1) @Max(50) Integer capacidad,
        FormaMesa forma,
        Boolean girada,
        @NotNull @DecimalMin("0") @DecimalMax("100") Double posX,
        @NotNull @DecimalMin("0") @DecimalMax("100") Double posY) {}
