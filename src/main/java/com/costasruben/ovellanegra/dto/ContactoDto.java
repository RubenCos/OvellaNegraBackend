package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.ContactoRestaurante;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContactoDto(Long id, @NotBlank @Size(max = 100) String nombre, @Size(max = 60) String cargo,
                          @Size(max = 30) String telefono, @Email @Size(max = 120) String correo,
                          @Size(max = 500) String notas) {

    public static ContactoDto of(ContactoRestaurante c) {
        return new ContactoDto(c.getId(), c.getNombre(), c.getCargo(), c.getTelefono(), c.getCorreo(), c.getNotas());
    }
}
