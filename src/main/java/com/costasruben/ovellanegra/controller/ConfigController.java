package com.costasruben.ovellanegra.controller;

import org.springframework.http.HttpStatus;
import java.util.List;
import com.costasruben.ovellanegra.service.SoporteService;
import com.costasruben.ovellanegra.service.AccesoService;
import com.costasruben.ovellanegra.dto.AccesoSoporteDto;
import com.costasruben.ovellanegra.dto.CambiarMiPinRequest;
import com.costasruben.ovellanegra.dto.CajaConfigDto;
import com.costasruben.ovellanegra.dto.DatosFiscalesDto;
import com.costasruben.ovellanegra.dto.MarcaDto;
import com.costasruben.ovellanegra.dto.MarcaRequest;
import com.costasruben.ovellanegra.dto.ModulosConfigDto;
import com.costasruben.ovellanegra.dto.PedidosConfigDto;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.service.CajaService;
import com.costasruben.ovellanegra.service.MarcaService;
import com.costasruben.ovellanegra.service.PedidoMesaService;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

/**
 * Configuración del restaurante autenticado.
 * Los módulos solo se consultan: los cambia la plataforma (PATCH /api/plataforma/restaurantes/{id}/modulos).
 * Los ajustes de caja los cambia el dueño desde el backoffice.
 */
@RestController
@RequestMapping("/api/config")
public class ConfigController {

    private final RestauranteRepository restauranteRepository;
    private final CajaService cajaService;
    private final MarcaService marcaService;
    private final PedidoMesaService pedidos;
    private final AccesoService acceso;
    private final SoporteService soporte;

    private final String urlQr;

    public ConfigController(RestauranteRepository restauranteRepository, CajaService cajaService,
                            MarcaService marcaService, PedidoMesaService pedidos, AccesoService acceso, SoporteService soporte,
                            @Value("${verifactu.url-qr}") String urlQr) {
        this.restauranteRepository = restauranteRepository;
        this.cajaService = cajaService;
        this.marcaService = marcaService;
        this.pedidos = pedidos;
        this.acceso = acceso;
        this.soporte = soporte;
        this.urlQr = urlQr;
    }

    /** GET /api/config/fiscal — datos del emisor para imprimir la factura y su QR. */
    @GetMapping("/fiscal")
    public DatosFiscalesDto fiscal() {
        Restaurante r = restauranteActual();
        return new DatosFiscalesDto(r.getNif(), r.getRazonSocial(), r.getDomicilio(), urlQr, r.isDemo());
    }

    /** GET /api/config/marca — nombre, logo, color, diseño y carta propia. También un dispositivo sin nadie dentro. */
    @GetMapping("/marca")
    public MarcaDto marca() {
        return marcaService.obtener();
    }

    /** PATCH /api/config/marca — solo ADMIN. */
    @PatchMapping("/marca")
    public MarcaDto guardarMarca(@Valid @RequestBody MarcaRequest request) {
        return marcaService.guardar(request);
    }

    /** GET /api/config/modules */
    @GetMapping("/modules")
    public ModulosConfigDto modules() {
        return new ModulosConfigDto(restauranteActual().isInventarioHabilitado());
    }

    /** GET /api/config/caja — ajustes de caja (arqueo ciego). */
    @GetMapping("/caja")
    public CajaConfigDto caja() {
        return cajaService.obtenerConfig();
    }

    /** GET /api/config/pedidos — si se puede pedir desde la mesa. */
    @GetMapping("/pedidos")
    public PedidosConfigDto pedidos() {
        return pedidos.config();
    }

    /** PATCH /api/config/pedidos — solo ADMIN. */
    @PatchMapping("/pedidos")
    public PedidosConfigDto guardarPedidos(@Valid @RequestBody PedidosConfigDto config) {
        return pedidos.guardarConfig(config);
    }

    /** PATCH /api/config/caja — solo ADMIN. */
    @PatchMapping("/caja")
    public CajaConfigDto guardarCaja(@Valid @RequestBody CajaConfigDto config) {
        return cajaService.guardarConfig(config);
    }

    /** PATCH /api/config/pin — el dueño cambia su PIN con el actual. Solo ADMIN. */
    @PatchMapping("/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarPin(@Valid @RequestBody CambiarMiPinRequest request) {
        acceso.cambiarPinRestaurante(request);
    }

    /** GET /api/config/accesos — cuándo ha entrado el soporte de OvellaNegra. Solo ADMIN. */
    @GetMapping("/accesos")
    public List<AccesoSoporteDto> accesos() {
        return soporte.ultimos();
    }

    private Restaurante restauranteActual() {
        return restauranteRepository.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }
}
