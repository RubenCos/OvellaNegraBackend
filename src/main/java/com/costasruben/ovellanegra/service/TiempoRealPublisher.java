package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.CartaEvento;
import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.MesaEvento;
import com.costasruben.ovellanegra.dto.PedidoMesaDto;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

/**
 * Único punto que publica por WebSocket. Todos los tópicos llevan el id del restaurante:
 * /topic/{rid}/cocina, /topic/{rid}/mesa/{mesaId}, /topic/{rid}/carta, /topic/{rid}/sala,
 * /topic/{rid}/pedidos y /topic/{rid}/red.
 * <p>
 * Dentro de una transacción el aviso sale después del commit: así quien lo recibe y recarga
 * ya ve los datos nuevos, y si la transacción se deshace no se avisa de nada.
 */
@Component
public class TiempoRealPublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public TiempoRealPublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void comanda(ComandaDto dto) {
        String base = base();
        enviar(base + "/cocina", dto);
        enviar(base + "/mesa/" + dto.getMesaId(), dto);
    }

    /** Una comanda que ha cambiado de mesa: también lo sabe quien tenga abierta la de antes. */
    public void comandaMovida(ComandaDto dto, Long mesaOrigenId) {
        comanda(dto);
        enviar(base() + "/mesa/" + mesaOrigenId, dto);
    }

    public void plato(Plato plato) {
        enviar(base() + "/carta",
                new CartaEvento(plato.getId(), Boolean.TRUE.equals(plato.getDisponible()), plato.getRacionesDisponibles()));
    }

    /** La carta ha cambiado en algo más que las raciones de un plato: quien la tenga abierta la vuelve a pedir. */
    public void carta() {
        enviar(base() + "/carta", new CartaEvento(null, false, null));
    }

    public void mesa(Mesa mesa) {
        enviar(base() + "/sala", new MesaEvento(mesa.getId(), mesa.getNumero(),
                mesa.getZona() == null ? null : mesa.getZona().getId(), mesa.getEstado()));
    }

    /** Un pedido nuevo desde un móvil, o uno que otro TPV acaba de atender. */
    public void pedido(PedidoMesaDto dto) {
        enviar(base() + "/pedidos", dto);
    }

    /** Ha cambiado la clave o el puente de la red del local: cada equipo lo pide con su token. La clave no viaja por aquí. */
    public void red() {
        enviar(base() + "/red", Map.of());
    }

    private static String base() {
        return "/topic/" + TenantContext.requerido();
    }

    private void enviar(String destino, Object cuerpo) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            messagingTemplate.convertAndSend(destino, cuerpo);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                messagingTemplate.convertAndSend(destino, cuerpo);
            }
        });
    }
}
