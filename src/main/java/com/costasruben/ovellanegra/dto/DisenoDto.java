package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstiloPlatos;
import com.costasruben.ovellanegra.enums.LetraCarta;
import com.costasruben.ovellanegra.enums.TemaCarta;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * El diseño del local. Lo ve cualquiera que abra la carta: el enlace de la web se limita a http y https, y de
 * Instagram se guarda solo el usuario, para que nadie cuele otra cosa en un enlace.
 */
public record DisenoDto(
        TemaCarta tema,
        @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "es un color como #F2F0EB") String colorFondo,
        LetraCarta letra,
        @Size(max = 300) String portadaUrl,
        EstiloPlatos estiloPlatos,
        @Size(max = 160) String bienvenida,
        @Pattern(regexp = "[0-9+() -]{6,20}", message = "no es un teléfono") String telefono,
        @Size(max = 100) @Pattern(regexp = "https?://[^\\s\"'<>]+", message = "es una dirección como https://tulocal.es") String web,
        @Pattern(regexp = "[A-Za-z0-9._]{1,30}", message = "es tu usuario, sin la @") String instagram,
        @Size(max = 80) String textoCartel,
        @Size(max = 200) @Pattern(regexp = "([^\\n]*\\n){0,3}[^\\n]*", message = "caben 4 líneas") String pieTicket) {}
