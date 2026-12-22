package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.GrupoOpcionesDto;
import com.costasruben.ovellanegra.service.OpcionesService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Extras y opciones. Leer: ADMIN y empleados (el TPV los ofrece al pedir); cambiar: ADMIN. */
@RestController
@RequestMapping("/api/opciones")
public class OpcionesController {

    private final OpcionesService opciones;

    public OpcionesController(OpcionesService opciones) {
        this.opciones = opciones;
    }

    @GetMapping
    public List<GrupoOpcionesDto> listar() {
        return opciones.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GrupoOpcionesDto crear(@Valid @RequestBody GrupoOpcionesDto grupo) {
        return opciones.crear(grupo);
    }

    @PutMapping("/{id}")
    public GrupoOpcionesDto modificar(@PathVariable Long id, @Valid @RequestBody GrupoOpcionesDto grupo) {
        return opciones.modificar(id, grupo);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void borrar(@PathVariable Long id) {
        opciones.borrar(id);
    }
}
