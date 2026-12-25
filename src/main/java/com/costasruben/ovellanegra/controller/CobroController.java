package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.service.CobroService;
import com.costasruben.ovellanegra.service.DevolucionService;
import com.costasruben.ovellanegra.service.FacturaCompletaService;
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
    private final FacturaCompletaService facturaCompletaService;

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

    /** POST /api/cobro/tickets/{id}/completa — canjea una simplificada por una factura completa (F3). Quien cobra. */
    @PostMapping("/tickets/{id}/completa")
    @ResponseStatus(HttpStatus.CREATED)
    public FacturaDto facturaCompleta(@PathVariable Long id, @Valid @RequestBody FacturaCompletaRequest req) {
        return facturaCompletaService.emitir(id, req.cliente());
    }

    /** POST /api/cobro/tickets/{id}/cliente — anula una completa con los datos del cliente mal y emite otra. */
    @PostMapping("/tickets/{id}/cliente")
    @ResponseStatus(HttpStatus.CREATED)
    public FacturaDto corregirCliente(@PathVariable Long id, @Valid @RequestBody FacturaCompletaRequest req) {
        return facturaCompletaService.corregirCliente(id, req.cliente());
    }

    /** POST /api/cobro/tickets/{id}/anular — anula la factura de una operación que no existió. */
    /** POST /api/cobro/tickets/repetido — la factura que un TPV imprimió sin conexión por una mesa ya cobrada: se registra y se anula. */
    @PostMapping("/tickets/repetido")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void repetido(@Valid @RequestBody CobroRepetidoRequest req) {
        facturaCompletaService.anularRepetida(req);
    }

    @PostMapping("/tickets/{id}/anular")
    public FacturaDto anular(@PathVariable Long id, @Valid @RequestBody AnularFacturaRequest req) {
        return facturaCompletaService.anular(id, req);
    }

    /** GET /api/cobro/clientes?nif=B12345674 — datos de la última factura de ese cliente; 404 si es nuevo. */
    @GetMapping("/clientes")
    public ClienteDto cliente(@RequestParam String nif) {
        return facturaCompletaService.buscarCliente(nif);
    }

    /** GET /api/cobro/abiertos — lo ya pagado de las mesas a medio cobrar: cada TPV lo guarda por si se queda sin conexión. */
    @GetMapping("/abiertos")
    public List<CobroAbiertoDto> abiertos() {
        return cobroService.abiertos();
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

    /** POST /api/cobro/mesas/{mesaNumero}/descuento — descuento o invitación de lo que queda por cobrar. ADMIN o ENCARGADO. */
    @PostMapping("/mesas/{mesaNumero}/descuento")
    public TicketDto descontar(@PathVariable Integer mesaNumero, @Valid @RequestBody DescuentoRequest request) {
        return cobroService.descontar(mesaNumero, request);
    }

    /** POST /api/cobro/mesas/{mesaNumero}/cerrar — cierra una mesa en la que todo lo que queda está invitado. ADMIN o ENCARGADO. */
    @PostMapping("/mesas/{mesaNumero}/cerrar")
    public TicketDto cerrarSinCobro(@PathVariable Integer mesaNumero, @Valid @RequestBody CerrarMesaRequest request) {
        return cobroService.cerrarSinCobro(mesaNumero, request.numeroTicket());
    }

    /** GET /api/cobro/recibos/{pagoId} — recibo imprimible de un pago (reimpresión) */
    @GetMapping("/recibos/{pagoId}")
    public ReciboDto getRecibo(@PathVariable Long pagoId) {
        return cobroService.obtenerRecibo(pagoId);
    }
}