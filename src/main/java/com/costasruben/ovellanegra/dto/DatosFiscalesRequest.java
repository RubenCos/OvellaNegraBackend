package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Datos del emisor que salen en las facturas y en los registros Verifactu. */
public record DatosFiscalesRequest(@NotBlank String nif,
                                   @NotBlank @Size(max = 120) String razonSocial,
                                   @NotBlank @Size(max = 200) String domicilio) {}
