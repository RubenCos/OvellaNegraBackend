package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.dto.MoverMesaRequest;
import com.costasruben.ovellanegra.entities.Comanda;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.PedidoMesa;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.EstadoPedido;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.ComandaRepository;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.PedidoMesaRepository;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.service.impl.MesaServiceImpl;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Pasa la cuenta de una mesa a otra, o junta las dos. Las comandas cambian de mesa tal cual, sin copiar líneas: cocina
 * no pierde lo empezado y lo ya pagado sigue en su plato. Por eso una mesa juntada puede tener más de una comanda.
 */
@Service
public class CambioMesaService {

    private final MesaRepository mesas;
    private final ComandaRepository comandas;
    private final TicketRepository tickets;
    private final PedidoMesaRepository pedidos;
    private final ComandaService comandaService;
    private final TiempoRealPublisher tiempoReal;

    public CambioMesaService(MesaRepository mesas, ComandaRepository comandas, TicketRepository tickets,
                             PedidoMesaRepository pedidos, ComandaService comandaService, TiempoRealPublisher tiempoReal) {
        this.mesas = mesas;
        this.comandas = comandas;
        this.tickets = tickets;
        this.pedidos = pedidos;
        this.comandaService = comandaService;
        this.tiempoReal = tiempoReal;
    }

    @Transactional
    public MesaDto mover(Long origenId, MoverMesaRequest req) {
        if (origenId.equals(req.destinoId())) throw new RestauranteException("Elige otra mesa.");
        // Siempre por id de menor a mayor: dos cambios cruzados (5→8 y 8→5) no se quedan esperándose.
        boolean origenPrimero = origenId < req.destinoId();
        Mesa primera = bloquear(Math.min(origenId, req.destinoId()));
        Mesa segunda = bloquear(Math.max(origenId, req.destinoId()));
        Mesa origen = origenPrimero ? primera : segunda;
        Mesa destino = origenPrimero ? segunda : primera;
        if (origen.esBarra() || destino.esBarra())
            throw new RestauranteException("La venta rápida de barra se cobra en el momento: no cambia de mesa.");

        List<Comanda> suyas = comandas.findComandasActivasPorMesa(origenId);
        if (suyas.isEmpty()) throw new RestauranteException("La mesa " + origen.getNumero() + " no tiene nada que mover.");
        boolean ocupada = destino.getEstado() != EstadoMesa.LIBRE || !comandas.findComandasActivasPorMesa(destino.getId()).isEmpty();
        if (ocupada && !Boolean.TRUE.equals(req.juntar()))
            throw new RestauranteException("La mesa " + destino.getNumero() + " está ocupada. Vuelve a elegirla si quieres juntarlas.");
        // Al aceptarlo iría a la mesa de antes, que ya no es la suya.
        if (pedidos.countByMesaIdAndEstadoAndFechaAfter(origenId, EstadoPedido.PENDIENTE, LocalDateTime.now().minus(PedidoMesa.CADUCA)) > 0)
            throw new RestauranteException("La mesa " + origen.getNumero() + " tiene un pedido del móvil sin atender: atiéndelo antes.");

        boolean conCuenta = moverCuenta(origen, destino);
        suyas.forEach(c -> c.setMesa(destino));
        origen.setEstado(EstadoMesa.LIBRE);
        destino.setEstado(conCuenta ? EstadoMesa.ESPERANDO_COBRO : EstadoMesa.OCUPADA);
        suyas.forEach(c -> comandaService.publicarMovida(c.getId(), origenId));
        tiempoReal.mesa(origen);
        tiempoReal.mesa(destino);
        return MesaServiceImpl.toDto(destino);
    }

    /** Queda como mucho una cuenta sin cobrar, la que ya tenga cobros. Devuelve si el destino se queda con alguna. */
    private boolean moverCuenta(Mesa origen, Mesa destino) {
        Ticket suya = tickets.findByMesaIdAndPagadoFalse(origen.getId()).orElse(null);
        Ticket otra = tickets.findByMesaIdAndPagadoFalse(destino.getId()).orElse(null);
        if (suya == null) return otra != null;
        if (otra != null) {
            if (!suya.getPagos().isEmpty() && !otra.getPagos().isEmpty())
                throw new RestauranteException("Las mesas " + origen.getNumero() + " y " + destino.getNumero()
                        + " tienen cobros a medias: termina de cobrar una antes de juntarlas.");
            // El total se recalcula al cobrar, así que la que no tiene cobros sobra.
            if (suya.getPagos().isEmpty()) {
                tickets.delete(suya);
                return true;
            }
            tickets.delete(otra);
        }
        suya.setMesa(destino);
        return true;
    }

    private Mesa bloquear(Long id) {
        return mesas.bloquear(id).orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + id));
    }
}
