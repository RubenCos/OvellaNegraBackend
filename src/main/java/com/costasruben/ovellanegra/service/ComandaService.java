package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.AnularLineaRequest;
import com.costasruben.ovellanegra.dto.AvancesRequest;
import com.costasruben.ovellanegra.dto.CambiarEstadoLineasRequest;
import com.costasruben.ovellanegra.enums.Curso;
import java.util.Optional;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.dto.LineaComandaDto;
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
    ComandaDto marcarPagada(Long comandaId, boolean sigueEnCocina);

    /**
     * Cierra una venta rápida al cobrarla: lo de barra se da por servido y lo de cocina sigue en su pantalla hasta
     * que se recoge.
     *
     * @param yaServida se cobró sin conexión y se sube ahora: todo salió hace rato
     */
    void cerrarVentaRapida(Long comandaId, boolean yaServida);

    /** Lo que costaría un pedido y cómo se leería, con las mismas comprobaciones que al hacerlo. No guarda nada. */
    List<LineaComandaDto> presupuestar(List<CrearComandaRequest.LineaRequest> lineas);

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

    /**
     * Varias líneas al mismo estado de una vez (un ticket de cocina). Solo avanza: de pendiente a
     * preparando o lista, de preparando a lista, y de lista a preparando para recuperar lo que no
     * se ha servido. Lo retenido no se toca hasta que se marcha.
     */
    ComandaDto cambiarEstadoLineas(Long comandaId, CambiarEstadoLineasRequest request);

    /** Saca a cocina lo retenido de ese curso y de los anteriores. */
    ComandaDto marchar(Long comandaId, Curso curso);

    /**
     * Aplica lo que un equipo hizo sin conexión. Ya ha pasado, así que lo que no se pueda aplicar (la línea se anuló,
     * la mesa se cobró, ya estaba así) se salta en vez de fallar. Solo se rechaza anular lo que no se debía.
     * Devuelve cómo han quedado las comandas tocadas.
     */
    List<ComandaDto> avanzar(AvancesRequest request);

    /** Avisa a cocina y a la mesa de cómo ha quedado la comanda tras un cambio hecho desde fuera (un descuento). */
    void publicar(Long comandaId);

    /** Lo mismo cuando la comanda acaba de cambiar de mesa: se avisa también a la de antes. */
    void publicarMovida(Long comandaId, Long mesaOrigenId);

    List<ComandaDto> obtenerComandasActivas();
    List<ComandaDto> obtenerPorMesa(Long mesaId);
    ComandaDto obtenerPorId(Long id);
}
