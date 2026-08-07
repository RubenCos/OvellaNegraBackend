package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ModulosConfigDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/config")
public class ConfigController {

    @Value("${app.modulo-inventario.enabled}")
    private boolean inventarioHabilitado;

    /** GET /api/config/modules — indica al admin que modulos opcionales estan activos. */
    @GetMapping("/modules")
    public ModulosConfigDto modules() {
        return new ModulosConfigDto(inventarioHabilitado);
    }
}
