package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Inventario;
import java.math.BigDecimal;
import java.util.List;

public interface InventarioService {
    List<Inventario> listarTodo();
    List<Inventario> listarStockBajo();
    Inventario obtenerPorId(Long id);
    Inventario crear(Inventario inventario);
    Inventario actualizar(Long id, Inventario inventario);
    void eliminar(Long id);
    /** Suma cantidad al stock actual (reposición) */
    Inventario reponer(Long id, BigDecimal cantidad);
    /** Reposición de varios a la vez, como en un albarán: o entran todos o ninguno. */
    java.util.List<Inventario> entrada(java.util.List<com.costasruben.ovellanegra.dto.EntradaMercanciaRequest.Entrada> lineas);
    /** Descuenta stock al confirmar una comanda como LISTA */
    void descontarStockPorComanda(Long comandaId);

    /** Descuenta el consumo de estas líneas (media ración, la mitad). */
    void descontarStock(java.util.List<com.costasruben.ovellanegra.entities.LineaComanda> lineas);
}
