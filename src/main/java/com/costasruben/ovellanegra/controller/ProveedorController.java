package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ProveedorDto;
import com.costasruben.ovellanegra.service.ProveedorService;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Proveedores: parte del módulo de inventario y solo del dueño. */
@RestController
@RequestMapping("/api/proveedores")
public class ProveedorController {

    private final ProveedorService proveedores;
    private final ModuloInventarioGuard moduloInventario;

    public ProveedorController(ProveedorService proveedores, ModuloInventarioGuard moduloInventario) {
        this.proveedores = proveedores;
        this.moduloInventario = moduloInventario;
    }

    /** Se ejecuta antes de cada endpoint: 403 si el restaurante no tiene el módulo. */
    @ModelAttribute
    void exigirModuloInventario() {
        moduloInventario.exigirHabilitado();
    }

    @GetMapping
    public List<ProveedorDto> listar() {
        return proveedores.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProveedorDto crear(@Valid @RequestBody ProveedorDto proveedor) {
        return proveedores.crear(proveedor);
    }

    @PutMapping("/{id}")
    public ProveedorDto modificar(@PathVariable Long id, @Valid @RequestBody ProveedorDto proveedor) {
        return proveedores.modificar(id, proveedor);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void borrar(@PathVariable Long id) {
        proveedores.borrar(id);
    }
}
