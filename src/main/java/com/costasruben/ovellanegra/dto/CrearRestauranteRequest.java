package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CrearRestauranteRequest(
        @NotBlank String nombre,
        @NotBlank @Pattern(regexp = "[a-z0-9-]{3,60}", message = "solo minúsculas, números y guiones (3-60)") String slug,
        @NotBlank @Size(max = 60) String codigo,
        @NotBlank @Size(min = 4, max = 20) String pin,
        boolean inventarioHabilitado,
        String nif, @Size(max = 120) String razonSocial, @Size(max = 200) String domicilio,
        /* Con carta, zonas y mesas de ejemplo. No admite NIF. */
        Boolean demo) {}
