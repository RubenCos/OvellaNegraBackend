package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.enums.CategoriaPlato;

import java.math.BigDecimal;
import java.util.List;

public interface PlatoService {
    List<PlatoDto> obtenerCarta();
    /** Todos los platos, disponibles o no — para gestión desde el backoffice. */
    List<PlatoDto> obtenerTodos();
    List<PlatoDto> obtenerPorCategoria(CategoriaPlato categoria);
    PlatoDto obtenerPorId(Long id);
    PlatoDto crear(PlatoDto dto);
    PlatoDto actualizar(Long id, PlatoDto dto);
    void cambiarDisponibilidad(Long id, boolean disponible);
    void actualizarRaciones(Long id, BigDecimal raciones);
    PlatoDto actualizarHabituales(Long id, BigDecimal raciones);
    PlatoDto sugerir(Long id, boolean activa, boolean soloHoy);
    void eliminar(Long id);
}
