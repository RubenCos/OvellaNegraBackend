package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.InformeVentasDto;
import com.costasruben.ovellanegra.dto.ResumenDto;
import com.costasruben.ovellanegra.service.InformesService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/** Ventas e informes para el dueño y su gestoría. Solo ADMIN. */
@RestController
@RequestMapping("/api/informes")
public class InformesController {

    private final InformesService informes;

    public InformesController(InformesService informes) {
        this.informes = informes;
    }

    /** GET /api/informes/resumen — la portada del backoffice. */
    @GetMapping("/resumen")
    public ResumenDto resumen() {
        return informes.resumen();
    }

    /** GET /api/informes/ventas?desde=2026-12-01&hasta=2026-12-31 — por días, con base e IVA. */
    @GetMapping("/ventas")
    public InformeVentasDto ventas(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return informes.ventas(desde, hasta);
    }

    /** GET /api/informes/facturas.csv?desde=&hasta= — factura a factura, para la gestoría. */
    @GetMapping(value = "/facturas.csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> facturas(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"facturas-" + desde + "-a-" + hasta + ".csv\"")
                .body(informes.facturasCsv(desde, hasta));
    }
}
