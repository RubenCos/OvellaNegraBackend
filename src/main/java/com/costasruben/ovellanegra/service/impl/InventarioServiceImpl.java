package com.costasruben.ovellanegra.service.impl;


import com.costasruben.ovellanegra.dto.EntradaMercanciaRequest;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import com.costasruben.ovellanegra.service.InventarioService;
import jakarta.persistence.LockModeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.entities.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventarioServiceImpl implements InventarioService {

    private final InventarioRepository       inventarioRepository;
    private final ComandaRepository          comandaRepository;
    private final PlatoIngredienteRepository platoIngredienteRepository;
    private final ProveedorRepository        proveedorRepository;
    private final EntityManager              em;

    @Override
    public List<Inventario> listarTodo() { return inventarioRepository.findAll(); }

    @Override
    public List<Inventario> listarStockBajo() { return inventarioRepository.findStockBajo(); }

    @Override
    public Inventario obtenerPorId(Long id) {
        return inventarioRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Ingrediente no encontrado: " + id));
    }

    @Override @Transactional
    public Inventario crear(Inventario inventario) {
        // Sin mínimo no hay aviso de stock bajo, pero la columna no admite null.
        if (inventario.getStockMinimo() == null) inventario.setStockMinimo(BigDecimal.ZERO);
        exigirProveedor(inventario.getProveedorId());
        return inventarioRepository.save(inventario);
    }

    @Override @Transactional
    public Inventario actualizar(Long id, Inventario datos) {
        Inventario inv = obtenerPorId(id);
        inv.setNombreIngrediente(datos.getNombreIngrediente());
        inv.setCantidad(datos.getCantidad());
        inv.setUnidad(datos.getUnidad());
        inv.setStockMinimo(datos.getStockMinimo() == null ? BigDecimal.ZERO : datos.getStockMinimo());
        exigirProveedor(datos.getProveedorId());
        inv.setProveedorId(datos.getProveedorId());
        inv.setImagenUrl(datos.getImagenUrl());
        return inventarioRepository.save(inv);
    }

    @Override @Transactional
    public void eliminar(Long id) {
        if (!inventarioRepository.existsById(id))
            throw new EntityNotFoundException("Ingrediente no encontrado: " + id);
        inventarioRepository.deleteById(id);
    }

    @Override @Transactional
    public Inventario reponer(Long id, BigDecimal cantidad) {
        Inventario inv = obtenerPorId(id);
        bloquear(Stream.of(inv));
        inv.setCantidad(inv.getCantidad().add(cantidad));
        log.info("Reposición '{}': +{} {} → total {}",
                inv.getNombreIngrediente(), cantidad, inv.getUnidad(), inv.getCantidad());
        return inventarioRepository.save(inv);
    }

    @Override @Transactional
    public List<Inventario> entrada(List<EntradaMercanciaRequest.Entrada> lineas) {
        bloquear(lineas.stream().map(l -> obtenerPorId(l.id())));
        return lineas.stream().map(l -> reponer(l.id(), l.cantidad())).toList();
    }

    /**
     * Coge turno en los ingredientes y relee cuánto queda: cocina y barra pueden despachar a la vez platos que gastan lo
     * mismo. De menor a mayor id, para que dos no se esperen el uno al otro.
     */
    private void bloquear(Stream<Inventario> ingredientes) {
        em.flush(); // releer descarta lo que esta misma operación hubiera cambiado sin guardar
        ingredientes.distinct().sorted(Comparator.comparing(Inventario::getId)).forEach(i -> em.refresh(i, LockModeType.PESSIMISTIC_WRITE));
    }

    private void exigirProveedor(Long id) {
        if (id != null && !proveedorRepository.existsById(id))
            throw new EntityNotFoundException("Proveedor no encontrado: " + id);
    }

    /**
     * Descuenta del inventario los ingredientes consumidos por cada línea
     * de la comanda. Se llama cuando el cocinero marca la comanda como LISTA.
     */
    @Override @Transactional
    public void descontarStockPorComanda(Long comandaId) {

        // JOIN FETCH: carga lineas + plato en una sola query, sin LAZY
        Comanda comanda = comandaRepository.findByIdWithLineas(comandaId)
                .orElseThrow(() -> new EntityNotFoundException("Comanda no encontrada: " + comandaId));

        if (comanda.getLineas() == null || comanda.getLineas().isEmpty()) {
            log.warn("Comanda #{} no tiene líneas, nada que descontar.", comandaId);
            return;
        }

        descontarStock(comanda.getLineas());
    }

    @Override
    @Transactional
    public void descontarStock(List<LineaComanda> lineas) {
        bloquear(lineas.stream().map(l -> l.getPlato().getId()).distinct()
                .flatMap(id -> platoIngredienteRepository.findByPlatoIdWithIngrediente(id).stream()).map(PlatoIngrediente::getIngrediente));
        for (LineaComanda linea : lineas) {
            Long platoId = linea.getPlato().getId();

            // JOIN FETCH: carga el Inventario dentro de cada PlatoIngrediente
            List<PlatoIngrediente> ingredientes =
                    platoIngredienteRepository.findByPlatoIdWithIngrediente(platoId);

            if (ingredientes.isEmpty()) {
                log.debug("Plato '{}' sin ingredientes asignados, se omite.",
                        linea.getPlato().getNombre());
                continue;
            }

            for (PlatoIngrediente pi : ingredientes) {
                Inventario inv = pi.getIngrediente();
                BigDecimal cantidadUsada = pi.getCantidadUsada();
                if (linea.getTamano() == TamanoRacion.MEDIA) {
                    cantidadUsada = cantidadUsada.divide(BigDecimal.valueOf(2), cantidadUsada.scale(), RoundingMode.HALF_UP);
                }
                BigDecimal consumo = cantidadUsada.multiply(BigDecimal.valueOf(linea.getCantidad()));

                BigDecimal antes  = inv.getCantidad();
                BigDecimal nuevo  = antes.subtract(consumo).max(BigDecimal.ZERO);
                inv.setCantidad(nuevo);
                inventarioRepository.save(inv);

                log.info("Stock '{}': {} - {} = {} {}",
                        inv.getNombreIngrediente(), antes, consumo, nuevo, inv.getUnidad());

                if (nuevo.compareTo(inv.getStockMinimo()) < 0)
                    log.warn("⚠ STOCK BAJO: '{}' → {} {} (mín: {})",
                            inv.getNombreIngrediente(), nuevo, inv.getUnidad(), inv.getStockMinimo());
            }
        }
    }
}
