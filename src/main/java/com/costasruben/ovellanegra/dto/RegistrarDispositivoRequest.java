package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.TipoDispositivo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Alta de un dispositivo con las credenciales del restaurante. */
public record RegistrarDispositivoRequest(
        @NotBlank String codigo,
        @NotBlank String pin,
        @NotBlank @Size(max = 60) String nombre,
        @NotNull TipoDispositivo tipo) {}
