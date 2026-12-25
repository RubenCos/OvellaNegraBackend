package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ModeloDto;
import com.costasruben.ovellanegra.service.CartaComunService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** De quién es la carta de este local. Se decide en «Mis establecimientos» (PropietarioController). */
@RestController
@RequestMapping("/api/config/modelo")
public class CartaComunController {

    private final CartaComunService servicio;

    public CartaComunController(CartaComunService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public ModeloDto modelo() {
        return servicio.deEsteLocal();
    }
}
