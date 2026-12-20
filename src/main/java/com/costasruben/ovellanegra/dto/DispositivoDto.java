package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.enums.TipoDispositivo;

import java.time.LocalDateTime;

public record DispositivoDto(Long id, String nombre, TipoDispositivo tipo, String serie, boolean activo, LocalDateTime fechaAlta) {
    public static DispositivoDto of(Dispositivo d) {
        return new DispositivoDto(d.getId(), d.getNombre(), d.getTipo(), d.getSerie(), d.isActivo(), d.getFechaAlta());
    }
}
