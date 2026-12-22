package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.MenuDto;
import com.costasruben.ovellanegra.service.MenuService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Menús del día. Leer: ADMIN y empleados; cambiar: ADMIN y ENCARGADO. Se borran como un plato (DELETE /api/carta/{id}). */
@RestController
@RequestMapping("/api/menus")
public class MenuController {

    private final MenuService menus;

    public MenuController(MenuService menus) {
        this.menus = menus;
    }

    @GetMapping
    public List<MenuDto> listar() {
        return menus.listar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MenuDto crear(@Valid @RequestBody MenuDto menu) {
        return menus.crear(menu);
    }

    @PutMapping("/{id}")
    public MenuDto modificar(@PathVariable Long id, @Valid @RequestBody MenuDto menu) {
        return menus.modificar(id, menu);
    }
}
