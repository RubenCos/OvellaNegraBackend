package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ModulosConfigDto;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Módulos contratados por el restaurante autenticado. El backoffice monta su navegación con esto. */
@RestController
@RequestMapping("/api/config")
public class ConfigController {

    private final RestauranteRepository restauranteRepository;

    public ConfigController(RestauranteRepository restauranteRepository) {
        this.restauranteRepository = restauranteRepository;
    }

    /** GET /api/config/modules */
    @GetMapping("/modules")
    public ModulosConfigDto modules() {
        return new ModulosConfigDto(restauranteActual().isInventarioHabilitado());
    }

    /** PATCH /api/config/modules — body {"inventario": true|false} */
    @PatchMapping("/modules")
    @Transactional
    public ModulosConfigDto actualizar(@RequestBody ModulosConfigDto dto) {
        Restaurante r = restauranteActual();
        r.setInventarioHabilitado(dto.isInventario());
        return new ModulosConfigDto(restauranteRepository.save(r).isInventarioHabilitado());
    }

    private Restaurante restauranteActual() {
        return restauranteRepository.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }
}
