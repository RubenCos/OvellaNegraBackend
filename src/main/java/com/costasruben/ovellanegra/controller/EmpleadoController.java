package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.AccesoService;
import com.costasruben.ovellanegra.tenant.DispositivosCaidos;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Empleados y dispositivos del restaurante. Todo ADMIN salvo la lista para entrar (DISPOSITIVO). */
@RestController
public class EmpleadoController {

    private final AccesoService accesoService;
    private final DispositivosCaidos caidos;

    public EmpleadoController(AccesoService accesoService, DispositivosCaidos caidos) {
        this.accesoService = accesoService;
        this.caidos = caidos;
    }

    /** Pantalla "¿Quién eres?" del dispositivo: empleados activos, sin PIN. La pide también al volver la red. */
    @GetMapping("/api/dispositivo/empleados")
    public List<EmpleadoDto> empleadosParaEntrar() {
        Sesion.actual().map(Sesion::dispositivoId).ifPresent(caidos::vuelve);
        return accesoService.empleadosParaEntrar();
    }

    @GetMapping("/api/empleados")
    public List<EmpleadoDto> listar() {
        return accesoService.listarEmpleados();
    }

    @PostMapping("/api/empleados")
    @ResponseStatus(HttpStatus.CREATED)
    public EmpleadoDto crear(@Valid @RequestBody EmpleadoRequest request) {
        return accesoService.crearEmpleado(request);
    }

    @PatchMapping("/api/empleados/{id}")
    public EmpleadoDto modificar(@PathVariable Long id, @Valid @RequestBody EmpleadoCambiosRequest request) {
        return accesoService.modificarEmpleado(id, request);
    }

    @PatchMapping("/api/empleados/{id}/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarPin(@PathVariable Long id, @Valid @RequestBody CambiarPinRequest request) {
        accesoService.cambiarPin(id, request);
    }

    @GetMapping("/api/dispositivos")
    public List<DispositivoDto> listarDispositivos() {
        return accesoService.listarDispositivos();
    }

    /** Dar de baja un dispositivo perdido: sus empleados ya no podrán entrar desde él. */
    @PatchMapping("/api/dispositivos/{id}")
    public DispositivoDto activarDispositivo(@PathVariable Long id, @RequestParam boolean activo) {
        return accesoService.activarDispositivo(id, activo);
    }
}
