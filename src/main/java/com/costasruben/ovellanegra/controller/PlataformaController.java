package com.costasruben.ovellanegra.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.SoporteService;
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
    private final SoporteService soporteService;

    public PlataformaController(PlataformaService plataformaService, VerifactuService verifactuService,
                                SoporteService soporteService) {
        this.plataformaService = plataformaService;
        this.verifactuService = verifactuService;
        this.soporteService = soporteService;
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

    /** Sin cuerpo genera uno al azar; con él pone el que se escriba. */
    @PostMapping("/restaurantes/{id}/pin")
    public PinGeneradoDto restablecerPin(@PathVariable Long id, @Valid @RequestBody(required = false) PinRestauranteRequest req) {
        return plataformaService.restablecerPin(id, req == null ? null : req.pin());
    }

    /** Un código para entrar en su backoffice (POST /api/auth/soporte). */
    @PostMapping("/restaurantes/{id}/acceso")
    public CodigoSoporteDto acceso(@PathVariable Long id, @AuthenticationPrincipal Sesion operador) {
        return soporteService.crearCodigo(id, operador.subject());
    }

    @PostMapping("/restaurantes/{id}/contactos")
    @ResponseStatus(HttpStatus.CREATED)
    public ContactoDto crearContacto(@PathVariable Long id, @Valid @RequestBody ContactoDto req) {
        return plataformaService.crearContacto(id, req);
    }

    @PutMapping("/restaurantes/{id}/contactos/{contactoId}")
    public ContactoDto modificarContacto(@PathVariable Long id, @PathVariable Long contactoId, @Valid @RequestBody ContactoDto req) {
        return plataformaService.modificarContacto(id, contactoId, req);
    }

    @DeleteMapping("/restaurantes/{id}/contactos/{contactoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void borrarContacto(@PathVariable Long id, @PathVariable Long contactoId) {
        plataformaService.borrarContacto(id, contactoId);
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
