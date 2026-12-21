package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.DevolucionRequest;
import com.costasruben.ovellanegra.dto.FacturaDto;
import com.costasruben.ovellanegra.dto.PagarTicketRequest;
import com.costasruben.ovellanegra.dto.ReciboDto;
import com.costasruben.ovellanegra.dto.TicketDto;
import com.costasruben.ovellanegra.service.CobroService;
import com.costasruben.ovellanegra.service.DevolucionService;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/cobro")
@RequiredArgsConstructor
public class CobroController {

    private final CobroService cobroService;
    private final DevolucionService devolucionService;

    /** GET /api/cobro/tickets?dia=2026-12-21 — facturas emitidas ese día (hoy si no se indica). ADMIN o ENCARGADO. */
    @GetMapping("/tickets")
    public List<FacturaDto> facturas(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia) {
        return devolucionService.delDia(dia != null ? dia : LocalDate.now(VerifactuService.ZONA));
    }

    /** GET /api/cobro/tickets/{id} — factura con sus líneas, lo devuelto y sus rectificativas. */
    @GetMapping("/tickets/{id}")
    public FacturaDto factura(@PathVariable Long id) {
        return devolucionService.detalle(id);
    }

    /** POST /api/cobro/tickets/{id}/devolucion — devuelve todo o unas líneas: emite una rectificativa R5. */
    @PostMapping("/tickets/{id}/devolucion")
    @ResponseStatus(HttpStatus.CREATED)
    public FacturaDto devolver(@PathVariable Long id, @Valid @RequestBody DevolucionRequest req) {
        return devolucionService.devolver(id, req);
    }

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