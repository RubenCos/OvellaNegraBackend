package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CerrarCajaRequest;
import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.dto.InformeCajaDto;
import com.costasruben.ovellanegra.service.CajaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/caja")
@RequiredArgsConstructor
public class CajaController {

    private final CajaService cajaService;

    /** GET /api/caja/hoy — informe en vivo del periodo aún no cerrado */
    @GetMapping("/hoy")
    public InformeCajaDto getInformeHoy() {
        return cajaService.obtenerInformeHoy();
    }

    /** POST /api/caja/cierre — persiste el cierre del periodo abierto */
    @PostMapping("/cierre")
    public ResponseEntity<CierreCajaDto> cerrarCaja(@Valid @RequestBody CerrarCajaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cajaService.cerrarCaja(request));
    }

    /** GET /api/caja/cierres — histórico de cierres, más reciente primero */
    @GetMapping("/cierres")
    public List<CierreCajaDto> getCierres() {
        return cajaService.listarCierres();
    }
}
