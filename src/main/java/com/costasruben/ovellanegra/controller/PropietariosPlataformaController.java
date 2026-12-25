package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.service.PropietarioService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Los dueños, vistos por el operador del SaaS. Exige un token PLATAFORMA (SecurityConfig). */
@RestController
@RequestMapping("/api/plataforma")
public class PropietariosPlataformaController {

    private final PropietarioService servicio;

    public PropietariosPlataformaController(PropietarioService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/propietarios")
    public List<PropietarioResumenDto> listar() {
        return servicio.listar();
    }

    @PostMapping("/propietarios")
    @ResponseStatus(HttpStatus.CREATED)
    public PropietarioResumenDto crear(@Valid @RequestBody CrearPropietarioRequest req) {
        return servicio.crear(req);
    }

    @PatchMapping("/propietarios/{id}")
    public PropietarioResumenDto modificar(@PathVariable Long id, @Valid @RequestBody PropietarioCambiosRequest req) {
        return servicio.modificar(id, req);
    }

    @PostMapping("/propietarios/{id}/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restablecerPin(@PathVariable Long id, @Valid @RequestBody PinPropietarioRequest req) {
        servicio.restablecerPin(id, req.pin());
    }

    /** Pone el dueño de un restaurante o, con null, se lo quita. */
    @PatchMapping("/restaurantes/{id}/propietario")
    public RestauranteDto asignar(@PathVariable Long id, @RequestBody AsignarPropietarioRequest req) {
        return servicio.asignar(id, req.propietarioId());
    }
}
