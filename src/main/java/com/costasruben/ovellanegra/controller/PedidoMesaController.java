package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.AceptarPedidoRequest;
import com.costasruben.ovellanegra.dto.PedidoMesaDto;
import com.costasruben.ovellanegra.dto.RechazarPedidoRequest;
import com.costasruben.ovellanegra.service.PedidoMesaService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Los pedidos que llegan de los móviles, vistos por el personal. Los del cliente están en PublicController. */
@RestController
@RequestMapping("/api/pedidos")
public class PedidoMesaController {

    private final PedidoMesaService pedidos;

    public PedidoMesaController(PedidoMesaService pedidos) {
        this.pedidos = pedidos;
    }

    @GetMapping
    public List<PedidoMesaDto> pendientes() {
        return pedidos.pendientes();
    }

    /** Pasa a cocina y a la cuenta de la mesa. */
    @PostMapping("/{id}/aceptar")
    public PedidoMesaDto aceptar(@PathVariable Long id, @RequestBody AceptarPedidoRequest req) {
        return pedidos.aceptar(id, req.quitar());
    }

    @PostMapping("/{id}/rechazar")
    public PedidoMesaDto rechazar(@PathVariable Long id, @Valid @RequestBody RechazarPedidoRequest req) {
        return pedidos.rechazar(id, req.motivo());
    }
}
