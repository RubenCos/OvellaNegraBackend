package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.AnularLineaRequest;
import java.util.Optional;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.Responsable;

import java.util.List;

public interface ComandaService {
    ComandaDto crearComanda(CrearComandaRequest request);
    ComandaDto cambiarEstado(Long comandaId, EstadoComanda nuevoEstado);

    /**
     * Marca como entregadas las líneas de un responsable (cocina o barra)
     * dentro de una comanda, independientemente del otro responsable. La
     * comanda solo pasa a EstadoComanda.ENTREGADO cuando todas sus líneas,
     * de cualquier responsable, están entregadas.
     */
    ComandaDto entregarLineasResponsable(Long comandaId, Responsable responsable);

    /**
     * Cierra una comanda tras cobrarla: la marca como pagada (deja de
     * contar para el ticket de la mesa) y, si aún no lo estaba, como
     * ENTREGADO. Distinto de cambiarEstado(ENTREGADO), que solo significa
     * "servida en mesa" y no implica que se haya cobrado.
     */
    ComandaDto marcarPagada(Long comandaId);

    /**
     * Cambia el estado de una línea individual y recalcula el estado
     * global de su comanda padre automáticamente.
     *
     * Reglas de derivación:
     *  - Todas PENDIENTE          → comanda PENDIENTE
     *  - Al menos 1 EN_PREPARACION → comanda EN_PREPARACION
     *  - Todas LISTA              → comanda LISTA  (y descuenta stock)
     */
    ComandaDto cambiarEstadoLinea(Long comandaId, Long lineaId, EstadoLinea nuevoEstado);

    /**
     * Anula {@code cantidad} unidades de una línea sin cobrar y devuelve sus raciones a la carta.
     * Si cocina aún no la ha empezado, la anula cualquiera; si no, solo ADMIN o ENCARGADO y con motivo.
     * Devuelve la comanda actualizada, o vacío si se ha quedado sin líneas y se ha borrado.
     */
    Optional<ComandaDto> anularLinea(Long comandaId, Long lineaId, AnularLineaRequest request);

    List<ComandaDto> obtenerComandasActivas();
    List<ComandaDto> obtenerPorMesa(Long mesaId);
    ComandaDto obtenerPorId(Long id);
}
