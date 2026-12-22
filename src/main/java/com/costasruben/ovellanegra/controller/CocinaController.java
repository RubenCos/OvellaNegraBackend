package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CambiarEstadoLineasRequest;
import com.costasruben.ovellanegra.enums.Curso;


import com.costasruben.ovellanegra.dto.AnularLineaRequest;
import com.costasruben.ovellanegra.dto.AvancesRequest;
import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.service.ComandaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/comandas")
@RequiredArgsConstructor
public class CocinaController {

    private final ComandaService comandaService;

    // ── REST ──────────────────────────────────────────────────

    @PostMapping
    public ResponseEntity<ComandaDto> crear(@Valid @RequestBody CrearComandaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(comandaService.crearComanda(request));
    }

    @GetMapping("/activas")
    public List<ComandaDto> getActivas() {
        return comandaService.obtenerComandasActivas();
    }

    @GetMapping("/mesa/{mesaId}")
    public List<ComandaDto> getPorMesa(@PathVariable Long mesaId) {
        return comandaService.obtenerPorMesa(mesaId);
    }

    @GetMapping("/{id}")
    public ComandaDto getById(@PathVariable Long id) {
        return comandaService.obtenerPorId(id);
    }

    /**
     * Cambia el estado de la comanda completa (usado para ENTREGADA).
     * PATCH /api/comandas/{id}/estado?estado=ENTREGADA
     */
    @PatchMapping("/{id}/estado")
    public ComandaDto cambiarEstado(@PathVariable Long id, @RequestParam EstadoComanda estado) {
        return comandaService.cambiarEstado(id, estado);
    }

    /**
     * Marca como entregadas las líneas de un responsable (cocina o barra),
     * sin depender de que el otro responsable haya terminado su parte.
     * PATCH /api/comandas/{id}/entregar?responsable=BARRA
     */
    @PatchMapping("/{id}/entregar")
    public ComandaDto entregarLineasResponsable(@PathVariable Long id, @RequestParam Responsable responsable) {
        return comandaService.entregarLineasResponsable(id, responsable);
    }

    /**
     * Cambia el estado de UNA LÍNEA individual dentro de la comanda.
     * El estado global de la comanda se recalcula automáticamente.
     * PATCH /api/comandas/{comandaId}/lineas/{lineaId}/estado?estado=EN_PREPARACION
     */
    @PatchMapping("/{comandaId}/lineas/{lineaId}/estado")
    public ComandaDto cambiarEstadoLinea(
            @PathVariable Long comandaId,
            @PathVariable Long lineaId,
            @RequestParam EstadoLinea estado) {
        return comandaService.cambiarEstadoLinea(comandaId, lineaId, estado);
    }

    /**
     * Varias líneas al mismo estado (empezar, tachar, despachar o recuperar un ticket de cocina).
     * POST /api/comandas/{comandaId}/lineas/estado
     */
    @PostMapping("/{comandaId}/lineas/estado")
    public ComandaDto cambiarEstadoLineas(@PathVariable Long comandaId, @Valid @RequestBody CambiarEstadoLineasRequest request) {
        return comandaService.cambiarEstadoLineas(comandaId, request);
    }

    /**
     * Saca a cocina lo que esperaba de ese curso y de los anteriores.
     * POST /api/comandas/{id}/marchar?curso=SEGUNDO
     */
    @PostMapping("/{id}/marchar")
    public ComandaDto marchar(@PathVariable Long id, @RequestParam Curso curso) {
        return comandaService.marchar(id, curso);
    }

    /**
     * Lo que un equipo hizo sin conexión con platos ya pedidos: empezar, terminar, marchar, servir o anular.
     * POST /api/comandas/avances
     */
    @PostMapping("/avances")
    public List<ComandaDto> avanzar(@Valid @RequestBody AvancesRequest request) {
        return comandaService.avanzar(request);
    }

    /**
     * Anula unidades de una línea sin cobrar. 204 si la comanda se queda vacía y se borra.
     * POST /api/comandas/{comandaId}/lineas/{lineaId}/anular
     */
    @PostMapping("/{comandaId}/lineas/{lineaId}/anular")
    public ResponseEntity<ComandaDto> anularLinea(@PathVariable Long comandaId, @PathVariable Long lineaId,
                                                  @Valid @RequestBody AnularLineaRequest request) {
        return comandaService.anularLinea(comandaId, lineaId, request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    // ── WebSocket (STOMP) ─────────────────────────────────────

    /** El servicio ya publica el cambio en /topic/{rid}/cocina; el tenant lo fija StompTenantInterceptor. */
    @MessageMapping("/cocina/confirmar")
    public void confirmarViaWs(ConfirmarEstadoMessage msg) {
        comandaService.cambiarEstado(msg.comandaId(), msg.estado());
    }

    public record ConfirmarEstadoMessage(Long comandaId, EstadoComanda estado) {}
}