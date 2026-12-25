package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.CartaComunService;
import com.costasruben.ovellanegra.service.PropietarioService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** «Mis establecimientos»: el dueño de varios locales elige uno y ve las cifras de todos. Solo con token PROPIETARIO. */
@RestController
@RequestMapping("/api/propietario")
public class PropietarioController {

    private final PropietarioService servicio;
    private final CartaComunService cartaComun;

    public PropietarioController(PropietarioService servicio, CartaComunService cartaComun) {
        this.servicio = servicio;
        this.cartaComun = cartaComun;
    }

    @GetMapping
    public PropietarioDto obtener(@AuthenticationPrincipal Sesion yo) {
        return servicio.obtener(yo.propietarioId());
    }

    /** Un token ADMIN de ese local, como el que da /api/auth/login con su código. */
    @PostMapping("/locales/{id}/entrar")
    public LoginResponse entrar(@AuthenticationPrincipal Sesion yo, @PathVariable Long id) {
        return servicio.entrar(yo.propietarioId(), id);
    }

    /** Qué pasaría si este local siguiera la carta de {@code modeloId}. No cambia nada. */
    @GetMapping("/locales/{id}/modelo")
    public CartaComunResumenDto resumenModelo(@AuthenticationPrincipal Sesion yo, @PathVariable Long id, @RequestParam Long modeloId) {
        return cartaComun.resumen(yo.propietarioId(), id, modeloId);
    }

    /** Que siga la carta, el diseño o los precios de otro de sus locales, o que vaya por su cuenta. */
    @PutMapping("/locales/{id}/modelo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seguirModelo(@AuthenticationPrincipal Sesion yo, @PathVariable Long id, @RequestBody SeguirModeloRequest req) {
        cartaComun.seguir(yo.propietarioId(), id, req);
    }

    @GetMapping("/ventas")
    public VentasLocalesDto ventas(@AuthenticationPrincipal Sesion yo,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return servicio.ventas(yo.propietarioId(), desde, hasta);
    }

    @GetMapping("/facturas")
    public List<FacturaLocalDto> facturas(@AuthenticationPrincipal Sesion yo,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia) {
        return servicio.facturas(yo.propietarioId(), dia);
    }

    @GetMapping(value = "/facturas.csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> csv(@AuthenticationPrincipal Sesion yo,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"facturas-todos-" + desde + "-a-" + hasta + ".csv\"")
                .body(servicio.facturasCsv(yo.propietarioId(), desde, hasta));
    }

    @PatchMapping("/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarPin(@AuthenticationPrincipal Sesion yo, @Valid @RequestBody CambiarPinPropietarioRequest req) {
        servicio.cambiarPin(yo.propietarioId(), req);
    }
}
