package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.FondoPlanoRequest;
import com.costasruben.ovellanegra.dto.MesaPlanoRequest;
import com.costasruben.ovellanegra.dto.ZonaDto;
import com.costasruben.ovellanegra.dto.ZonaRequest;
import com.costasruben.ovellanegra.service.ZonaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Zonas y plano de mesas. Leer: ADMIN y empleados (el TPV pinta la sala); cambiar: ADMIN. */
@RestController
@RequestMapping("/api/zonas")
public class ZonaController {

    private final ZonaService zonaService;

    public ZonaController(ZonaService zonaService) {
        this.zonaService = zonaService;
    }

    @GetMapping
    public List<ZonaDto> listar() {
        return zonaService.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ZonaDto crear(@Valid @RequestBody ZonaRequest request) {
        return zonaService.crear(request);
    }

    @PatchMapping("/{id}")
    public ZonaDto modificar(@PathVariable Long id, @Valid @RequestBody ZonaRequest request) {
        return zonaService.modificar(id, request);
    }

    /** Imagen del local bajo las mesas (subida antes a /api/media/planos); {"url": null} la quita. */
    @PutMapping("/{id}/fondo")
    public ZonaDto cambiarFondo(@PathVariable Long id, @Valid @RequestBody FondoPlanoRequest request) {
        return zonaService.cambiarFondo(id, request.url());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void borrar(@PathVariable Long id) {
        zonaService.borrar(id);
    }

    /** Guarda el plano completo de la zona (lo que hace el botón "Guardar plano" del editor). */
    @PutMapping("/{id}/mesas")
    public ZonaDto guardarPlano(@PathVariable Long id, @RequestBody List<@Valid MesaPlanoRequest> plano) {
        return zonaService.guardarPlano(id, plano);
    }
}
