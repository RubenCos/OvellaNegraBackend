package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProveedorDto(
        Long id,
        @NotBlank(message = "indica el nombre") @Size(max = 100) String nombre,
        @Size(max = 100) String contacto,
        @Size(max = 30) String telefono,
        @Email(message = "no es un correo válido") @Size(max = 120) String correo,
        @Size(max = 500) String notas) {}
