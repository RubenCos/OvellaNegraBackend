package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Cliente;
import com.costasruben.ovellanegra.enums.TipoIdentificacion;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cliente de una factura completa. El {@code pais} (ISO, dos letras) solo hace falta si no es un NIF español. */
public record ClienteDto(@NotNull(message = "indica el tipo de identificación") TipoIdentificacion tipoId,
                         @NotBlank(message = "falta el número de identificación") @Size(max = 20) String identificacion,
                         String pais,
                         @NotBlank(message = "falta el nombre") @Size(max = 120) String nombre,
                         @NotBlank(message = "falta el domicilio") @Size(max = 200) String domicilio) {

    public static ClienteDto of(Cliente c) {
        return c == null ? null : new ClienteDto(c.getTipoId(), c.getIdentificacion(), c.getPais(), c.getNombre(), c.getDomicilio());
    }
}
