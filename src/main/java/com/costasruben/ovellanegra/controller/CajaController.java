package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CerrarCajaRequest;
import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.dto.InformeCajaDto;
import com.costasruben.ovellanegra.dto.MovimientoCajaDto;
import com.costasruben.ovellanegra.dto.MovimientoCajaRequest;
import com.costasruben.ovellanegra.service.AccesoService;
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
    private final AccesoService accesoService;

    /** GET /api/caja/hoy — informe X: el periodo aún no cerrado, en vivo */
    @GetMapping("/hoy")
    public InformeCajaDto getInformeHoy() {
        return cajaService.obtenerInformeHoy();
    }

    /** POST /api/caja/cierre — cierre Z del periodo abierto. 409 si quedan mesas abiertas y no se fuerza. */
    @PostMapping("/cierre")
    public ResponseEntity<CierreCajaDto> cerrarCaja(@Valid @RequestBody CerrarCajaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cajaService.cerrarCaja(request));
    }

    /** GET /api/caja/responsables — nombres de los encargados en activo, para elegir quién firma el cierre. ADMIN o ENCARGADO. */
    @GetMapping("/responsables")
    public List<String> responsables() {
        return accesoService.responsables();
    }

    /** POST /api/caja/movimientos — entrada o salida de efectivo (proveedor, propinas, cambio). ADMIN o ENCARGADO. */
    @PostMapping("/movimientos")
    public ResponseEntity<MovimientoCajaDto> registrarMovimiento(@Valid @RequestBody MovimientoCajaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cajaService.registrarMovimiento(request));
    }

    /** GET /api/caja/cierres/{id} — un Z con su informe congelado, para verlo o reimprimirlo */
    @GetMapping("/cierres/{id}")
    public CierreCajaDto getCierre(@PathVariable Long id) {
        return cajaService.obtenerCierre(id);
    }

    /** GET /api/caja/cierres — histórico de cierres, más reciente primero */
    @GetMapping("/cierres")
    public List<CierreCajaDto> getCierres() {
        return cajaService.listarCierres();
    }
}
