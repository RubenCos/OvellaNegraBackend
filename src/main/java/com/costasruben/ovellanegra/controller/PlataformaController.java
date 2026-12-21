package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import com.costasruben.ovellanegra.service.PlataformaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Panel del operador del SaaS. Todo menos /login exige un token PLATAFORMA (SecurityConfig). */
@RestController
@RequestMapping("/api/plataforma")
public class PlataformaController {

    private final PlataformaService plataformaService;
    private final VerifactuService verifactuService;

    public PlataformaController(PlataformaService plataformaService, VerifactuService verifactuService) {
        this.plataformaService = plataformaService;
        this.verifactuService = verifactuService;
    }

    @PostMapping("/login")
    public TokenDto login(@Valid @RequestBody LoginPlataformaRequest req) {
        return plataformaService.login(req);
    }

    @PostMapping("/restaurantes")
    @ResponseStatus(HttpStatus.CREATED)
    public RestauranteDto crear(@Valid @RequestBody CrearRestauranteRequest req) {
        return plataformaService.crear(req);
    }

    @GetMapping("/restaurantes")
    public List<RestauranteDto> listar() {
        return plataformaService.listar();
    }

    @GetMapping("/restaurantes/{id}")
    public RestauranteDetalleDto detalle(@PathVariable Long id) {
        return plataformaService.detalle(id);
    }

    @PatchMapping("/restaurantes/{id}/suspension")
    public RestauranteDto suspender(@PathVariable Long id, @Valid @RequestBody SuspenderRequest req) {
        return plataformaService.suspender(id, req.motivo());
    }

    @DeleteMapping("/restaurantes/{id}/suspension")
    public RestauranteDto reactivar(@PathVariable Long id) {
        return plataformaService.reactivar(id);
    }

    @PostMapping("/restaurantes/{id}/pin")
    public PinGeneradoDto restablecerPin(@PathVariable Long id) {
        return plataformaService.restablecerPin(id);
    }

    @PatchMapping("/restaurantes/{id}/modulos")
    public ModulosConfigDto cambiarModulos(@PathVariable Long id, @RequestBody ModulosConfigDto modulos) {
        return plataformaService.cambiarModulos(id, modulos);
    }

    @PatchMapping("/restaurantes/{id}/fiscal")
    public RestauranteDto cambiarDatosFiscales(@PathVariable Long id, @Valid @RequestBody DatosFiscalesRequest req) {
        return plataformaService.cambiarDatosFiscales(id, req);
    }

    @GetMapping("/restaurantes/{id}/verifactu")
    public VerifactuResumenDto verifactu(@PathVariable Long id) {
        return verifactuService.resumen(id);
    }

    /** Corrige un registro rechazado o aceptado con errores: emite otro con los datos fiscales de ahora. */
    @PostMapping("/restaurantes/{id}/verifactu/{registroId}/reenviar")
    public VerifactuResumenDto reenviar(@PathVariable Long id, @PathVariable Long registroId,
                                        @RequestBody ReenviarRegistroRequest req) {
        return verifactuService.reenviar(id, registroId, req.noCensado());
    }

    @PatchMapping("/restaurantes/{id}/dispositivos/{dispositivoId}")
    public DispositivoDto activarDispositivo(@PathVariable Long id, @PathVariable Long dispositivoId,
                                             @RequestParam boolean activo) {
        return plataformaService.activarDispositivo(id, dispositivoId, activo);
    }
}
