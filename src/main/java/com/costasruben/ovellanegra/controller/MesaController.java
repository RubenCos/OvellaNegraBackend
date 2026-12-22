package com.costasruben.ovellanegra.controller;


import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.dto.MesaPosicionRequest;
import com.costasruben.ovellanegra.dto.MesaQrDto;
import com.costasruben.ovellanegra.dto.MoverMesaRequest;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.service.CambioMesaService;
import com.costasruben.ovellanegra.service.MesaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/mesas")
@RequiredArgsConstructor
public class MesaController {

    private final MesaService mesaService;
    private final CambioMesaService cambioMesa;

    @GetMapping
    public List<MesaDto> listar() {
        return mesaService.listarTodas();
    }

    /** POST /api/mesas/barra — la mesa de la venta rápida de este TPV; la crea si aún no existe. */
    @PostMapping("/barra")
    public MesaDto barra() {
        return mesaService.barra();
    }

    /** GET /api/mesas/qr — el código del QR de cada mesa. ADMIN. */
    @GetMapping("/qr")
    public List<MesaQrDto> codigosQr() {
        return mesaService.codigosQr();
    }

    /** POST /api/mesas/{id}/qr — cambia el código de una mesa: el QR impreso deja de valer. ADMIN. */
    @PostMapping("/{id}/qr")
    public MesaQrDto renovarQr(@PathVariable Long id) {
        return mesaService.renovarQr(id);
    }

    @GetMapping("/{id}")
    public MesaDto getById(@PathVariable Long id) {
        return mesaService.obtenerPorId(id);
    }

    @GetMapping("/numero/{numero}")
    public MesaDto getByNumero(@PathVariable Integer numero) {
        return mesaService.obtenerPorNumero(numero);
    }

    /** POST /api/mesas — ADMIN, como cambiar a mano su estado o su sitio. */
    @PostMapping
    public ResponseEntity<MesaDto> crear(@RequestBody MesaDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mesaService.crear(dto));
    }

    /** POST /api/mesas/{id}/mover — pasa su cuenta a otra mesa, o la junta con la de esa mesa. */
    @PostMapping("/{id}/mover")
    public MesaDto mover(@PathVariable Long id, @Valid @RequestBody MoverMesaRequest request) {
        return cambioMesa.mover(id, request);
    }

    @PatchMapping("/{id}/estado")
    public MesaDto cambiarEstado(@PathVariable Long id, @RequestParam EstadoMesa estado) {
        return mesaService.cambiarEstado(id, estado);
    }

    @PatchMapping("/{id}/posicion")
    public MesaDto actualizarPosicion(@PathVariable Long id, @Valid @RequestBody MesaPosicionRequest request) {
        return mesaService.actualizarPosicion(id, request);
    }
}
