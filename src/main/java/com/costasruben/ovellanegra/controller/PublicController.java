package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.service.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * API del cliente en mesa (QR), sin login. El restaurante sale del slug: TenantFilter lo resuelve antes de llegar
 * aquí, así que {slug} no se usa en los métodos. Quien pide se identifica con el código al azar de su mesa y solo
 * ve su propio pedido.
 */
@RestController
@RequestMapping("/api/public/{slug}")
public class PublicController {

    private final PlatoService platoService;
    private final MarcaService marcaService;
    private final MenuService menuService;
    private final OpcionesService opcionesService;
    private final PedidoMesaService pedidos;

    public PublicController(PlatoService platoService, MarcaService marcaService, MenuService menuService,
                            OpcionesService opcionesService, PedidoMesaService pedidos) {
        this.platoService = platoService;
        this.marcaService = marcaService;
        this.menuService = menuService;
        this.opcionesService = opcionesService;
        this.pedidos = pedidos;
    }

    /** Nombre, logo, color y diseño del local, sus secciones y su historia, para pintar la carta. */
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

    /** La mesa del QR: su número y si se puede pedir desde ella. 404 si el código ya no vale. */
    @GetMapping("/mesa/{codigo}")
    public MesaPublicaDto mesa(@PathVariable String codigo) {
        return pedidos.mesa(codigo);
    }

    /** El pedido queda pendiente hasta que un camarero lo acepta en el TPV. */
    @PostMapping("/mesa/{codigo}/pedidos")
    @ResponseStatus(HttpStatus.CREATED)
    public PedidoMesaDto pedir(@PathVariable String codigo, @Valid @RequestBody PedidoMesaRequest request) {
        return pedidos.pedir(codigo, request);
    }

    /** Cómo va un pedido, para el móvil que lo hizo. */
    @GetMapping("/pedidos/{clave}")
    public PedidoMesaDto pedido(@PathVariable String clave) {
        return pedidos.consultar(clave);
    }
}
