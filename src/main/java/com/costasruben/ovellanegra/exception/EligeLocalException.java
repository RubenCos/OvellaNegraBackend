package com.costasruben.ovellanegra.exception;

import com.costasruben.ovellanegra.dto.LocalElegibleDto;

import java.util.List;
import java.util.stream.Collectors;

/** Un dueño con varios locales registra un dispositivo sin decir para cuál: 409 (ELIGE_LOCAL) con la lista. */
public class EligeLocalException extends RuntimeException {

    private final transient List<LocalElegibleDto> locales;

    public EligeLocalException(List<LocalElegibleDto> locales) {
        // El mensaje lo leen las apps anteriores a la 1.0.25, que no saben preguntar.
        super("Elige el establecimiento: " + locales.stream().map(LocalElegibleDto::nombre).collect(Collectors.joining(", "))
                + ". Si no te deja, usa el código y el PIN del establecimiento.");
        this.locales = List.copyOf(locales);
    }

    public List<LocalElegibleDto> getLocales() { return locales; }
}
