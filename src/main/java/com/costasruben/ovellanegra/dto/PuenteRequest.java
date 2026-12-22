package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Este TPV hace de puente, o deja de haberlo. Las direcciones son las suyas en la red del local (IPv4). */
public record PuenteRequest(boolean activo,
                            @NotNull @Size(max = 8) List<@NotNull @Pattern(regexp = PuenteRequest.IPV4, message = "La dirección no es válida") String> direcciones) {

    static final String IPV4 = "(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}";
}
