package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.TipoDispositivo;

import java.util.List;

/**
 * Lo que un equipo necesita para hablar con los demás del local sin pasar por internet: la clave con la que cifran,
 * quién es él y dónde está el que hace de puente (null si no hay ninguno).
 */
public record RedLocalDto(String clave, String serie, String nombre, TipoDispositivo tipo, Puente puente) {

    /** El TPV por el que pasan los mensajes, con sus direcciones en la red del local. */
    public record Puente(String serie, String nombre, List<String> direcciones) {}
}
