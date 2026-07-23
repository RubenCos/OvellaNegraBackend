package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.PagarTicketRequest;
import com.costasruben.ovellanegra.dto.ReciboDto;
import com.costasruben.ovellanegra.dto.TicketDto;
import com.costasruben.ovellanegra.service.CobroService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cobro")
@RequiredArgsConstructor
public class CobroController {

    private final CobroService cobroService;

    /** POST /api/cobro/ticket/{mesaNumero} — genera ticket por número de mesa */
    @PostMapping("/ticket/{mesaNumero}")
    public TicketDto generarTicket(@PathVariable Integer mesaNumero) {
        return cobroService.generarTicketPorNumero(mesaNumero);
    }

    /** GET /api/cobro/ticket/{mesaNumero} — consulta ticket activo por número de mesa */
    @GetMapping("/ticket/{mesaNumero}")
    public TicketDto getTicketActivo(@PathVariable Integer mesaNumero) {
        return cobroService.obtenerTicketActivoPorNumero(mesaNumero);
    }

    /** POST /api/cobro/pagar — registra el pago */
    @PostMapping("/pagar")
    public TicketDto pagar(@Valid @RequestBody PagarTicketRequest request) {
        return cobroService.pagar(request);
    }

    /** GET /api/cobro/recibos/{pagoId} — recibo imprimible de un pago (reimpresión) */
    @GetMapping("/recibos/{pagoId}")
    public ReciboDto getRecibo(@PathVariable Long pagoId) {
        return cobroService.obtenerRecibo(pagoId);
    }
}