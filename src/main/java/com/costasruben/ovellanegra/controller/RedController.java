package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.PuenteRequest;
import com.costasruben.ovellanegra.dto.RedLocalDto;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.RedService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Cómo se encuentran los equipos del local para seguir hablándose cuando no hay internet. */
@RestController
public class RedController {

    private final RedService red;

    public RedController(RedService red) { this.red = red; }

    /** GET /api/dispositivo/red — con el token del dispositivo: también antes de que entre nadie. */
    @GetMapping("/api/dispositivo/red")
    public RedLocalDto obtener(@AuthenticationPrincipal Sesion quien) {
        return red.obtener(quien);
    }

    /** PUT /api/dispositivo/red — el puente dice sus direcciones. Con el token del dispositivo. */
    @PutMapping("/api/dispositivo/red")
    public RedLocalDto anunciar(@AuthenticationPrincipal Sesion quien, @Valid @RequestBody PuenteRequest request) {
        return red.anunciar(quien, request);
    }

    /** PUT /api/red/puente — este TPV hace de puente, o deja de haberlo. Solo el encargado. */
    @PutMapping("/api/red/puente")
    public RedLocalDto ponerPuente(@AuthenticationPrincipal Sesion quien, @Valid @RequestBody PuenteRequest request) {
        return red.ponerPuente(quien, request);
    }
}
