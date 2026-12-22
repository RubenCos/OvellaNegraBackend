package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.AccionLinea;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Un cambio en una línea, dicha por la clave que le puso el TPV o, si no tiene, por su id: sin conexión se trabaja
 * con platos que el servidor aún no ha visto. {@code cantidad} y {@code motivo} son para anular.
 */
public record AvanceLinea(@Size(max = 60) String clave, Long lineaId, @NotNull AccionLinea accion,
                          @Min(1) Integer cantidad, @Size(max = 120) String motivo) {}
