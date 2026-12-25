package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.entities.Restaurante;

import java.time.LocalDateTime;

/** Restaurante visto desde la plataforma, con su uso: dispositivos y empleados activos y la última comanda. */
public record RestauranteDto(Long id, String nombre, String slug, String codigo, boolean inventarioHabilitado,
                             boolean activo, LocalDateTime fechaAlta, LocalDateTime suspendidoDesde,
                             String motivoSuspension, long dispositivosActivos, long empleadosActivos,
                             LocalDateTime ultimaActividad, String nif, String razonSocial, String domicilio, boolean demo,
                             Long propietarioId) {

    public static RestauranteDto of(Restaurante r) {
        return of(r, 0, 0, null);
    }

    public static RestauranteDto of(Restaurante r, long dispositivos, long empleados, LocalDateTime ultimaActividad) {
        return new RestauranteDto(r.getId(), r.getNombre(), r.getSlug(), r.getCodigo(), r.isInventarioHabilitado(),
                r.isActivo(), r.getFechaAlta(), r.getSuspendidoDesde(), r.getMotivoSuspension(),
                dispositivos, empleados, ultimaActividad, r.getNif(), r.getRazonSocial(), r.getDomicilio(), r.isDemo(),
                r.getPropietarioId());
    }
}
