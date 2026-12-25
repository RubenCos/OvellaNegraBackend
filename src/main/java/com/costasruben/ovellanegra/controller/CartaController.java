package com.costasruben.ovellanegra.controller;


import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.service.PlatoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/carta")
@RequiredArgsConstructor
public class CartaController {

    private final PlatoService platoService;

    /** GET /api/carta — todos los platos disponibles */
    @GetMapping
    public List<PlatoDto> getCarta() {
        return platoService.obtenerCarta();
    }

    /** GET /api/carta/admin/todas — todos los platos, incluidos los no disponibles (gestión) */
    @GetMapping("/admin/todas")
    public List<PlatoDto> getTodas() {
        return platoService.obtenerTodos();
    }

    /** GET /api/carta/categoria/{cat} */
    @GetMapping("/categoria/{categoria}")
    public List<PlatoDto> getPorCategoria(@PathVariable CategoriaPlato categoria) {
        return platoService.obtenerPorCategoria(categoria);
    }

    /** GET /api/carta/{id} */
    @GetMapping("/{id}")
    public PlatoDto getById(@PathVariable Long id) {
        return platoService.obtenerPorId(id);
    }

    /** POST /api/carta — crear plato. Cambiar la carta: ADMIN y ENCARGADO; borrar, solo ADMIN. */
    @PostMapping
    public ResponseEntity<PlatoDto> crear(@Valid @RequestBody PlatoDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(platoService.crear(dto));
    }

    /** PUT /api/carta/{id} */
    @PutMapping("/{id}")
    public PlatoDto actualizar(@PathVariable Long id, @Valid @RequestBody PlatoDto dto) {
        return platoService.actualizar(id, dto);
    }

    /** PATCH /api/carta/{id}/disponibilidad */
    @PatchMapping("/{id}/disponibilidad")
    public ResponseEntity<Void> disponibilidad(@PathVariable Long id, @RequestParam boolean disponible) {
        platoService.cambiarDisponibilidad(id, disponible);
        return ResponseEntity.noContent().build();
    }

    /** PATCH /api/carta/{id}/raciones — fija las raciones disponibles hoy (null = sin límite) */
    @PatchMapping("/{id}/raciones")
    public ResponseEntity<Void> raciones(@PathVariable Long id, @RequestParam(required = false) BigDecimal cantidad) {
        platoService.actualizarRaciones(id, cantidad);
        return ResponseEntity.noContent().build();
    }

    /** PATCH /api/carta/{id}/raciones-habituales — las que vuelve a tener cada mañana (sin cantidad = no se reponen) */
    @PatchMapping("/{id}/raciones-habituales")
    public PlatoDto racionesHabituales(@PathVariable Long id, @RequestParam(required = false) BigDecimal cantidad) {
        return platoService.actualizarHabituales(id, cantidad);
    }

    /** PATCH /api/carta/{id}/sugerencia — la pone o la quita; con soloHoy se quita sola al acabar el día */
    @PatchMapping("/{id}/sugerencia")
    public PlatoDto sugerencia(@PathVariable Long id, @RequestParam boolean activa, @RequestParam(defaultValue = "true") boolean soloHoy) {
        return platoService.sugerir(id, activa, soloHoy);
    }

    /** DELETE /api/carta/{id} */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        platoService.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}