package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.dto.GrupoOpcionesDto;
import com.costasruben.ovellanegra.dto.MarcaDto;
import com.costasruben.ovellanegra.dto.MenuDto;
import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.MarcaService;
import com.costasruben.ovellanegra.service.MenuService;
import com.costasruben.ovellanegra.service.MesaService;
import com.costasruben.ovellanegra.service.OpcionesService;
import com.costasruben.ovellanegra.service.PlatoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * API del cliente en mesa (QR), sin login. El restaurante sale del slug:
 * TenantFilter lo resuelve antes de llegar aquí, así que {slug} no se usa en los métodos.
 */
@RestController
@RequestMapping("/api/public/{slug}")
public class PublicController {

    private final PlatoService platoService;
    private final MesaService mesaService;
    private final ComandaService comandaService;
    private final MarcaService marcaService;
    private final MenuService menuService;
    private final OpcionesService opcionesService;

    public PublicController(PlatoService platoService, MesaService mesaService, ComandaService comandaService,
                            MarcaService marcaService, MenuService menuService, OpcionesService opcionesService) {
        this.platoService = platoService;
        this.mesaService = mesaService;
        this.comandaService = comandaService;
        this.marcaService = marcaService;
        this.menuService = menuService;
        this.opcionesService = opcionesService;
    }

    /** Nombre, logo y color del local, para la cabecera de la carta. */
    @GetMapping("/marca")
    public MarcaDto marca() {
        return marcaService.obtener();
    }

    @GetMapping("/carta")
    public List<PlatoDto> carta() {
        return platoService.obtenerCarta();
    }

    /** Menús del día disponibles, con lo que se puede elegir de cada parte. */
    @GetMapping("/menus")
    public List<MenuDto> menus() {
        return menuService.disponibles();
    }

    /** Extras y opciones de los platos. */
    @GetMapping("/opciones")
    public List<GrupoOpcionesDto> opciones() {
        return opcionesService.listar();
    }

    @GetMapping("/carta/categoria/{categoria}")
    public List<PlatoDto> cartaPorCategoria(@PathVariable CategoriaPlato categoria) {
        return platoService.obtenerPorCategoria(categoria);
    }

    @GetMapping("/mesas")
    public List<MesaDto> mesas() {
        return mesaService.listarTodas();
    }

    @GetMapping("/mesas/numero/{numero}")
    public MesaDto mesaPorNumero(@PathVariable Integer numero) {
        return mesaService.obtenerPorNumero(numero);
    }

    @PostMapping("/comandas")
    @ResponseStatus(HttpStatus.CREATED)
    public ComandaDto crearComanda(@Valid @RequestBody CrearComandaRequest request) {
        return comandaService.crearComanda(request);
    }

    @GetMapping("/comandas/mesa/{mesaId}")
    public List<ComandaDto> comandasDeMesa(@PathVariable Long mesaId) {
        return comandaService.obtenerPorMesa(mesaId);
    }
}
