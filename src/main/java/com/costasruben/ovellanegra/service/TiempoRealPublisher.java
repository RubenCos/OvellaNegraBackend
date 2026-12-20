package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.CartaEvento;
import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Único punto que publica por WebSocket. Todos los tópicos llevan el id del
 * restaurante: /topic/{rid}/cocina, /topic/{rid}/mesa/{mesaId} y /topic/{rid}/carta.
 */
@Component
public class TiempoRealPublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public TiempoRealPublisher(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void comanda(ComandaDto dto) {
        String base = "/topic/" + TenantContext.requerido();
        messagingTemplate.convertAndSend(base + "/cocina", dto);
        messagingTemplate.convertAndSend(base + "/mesa/" + dto.getMesaId(), dto);
    }

    public void plato(Plato plato) {
        messagingTemplate.convertAndSend("/topic/" + TenantContext.requerido() + "/carta",
                new CartaEvento(plato.getId(), Boolean.TRUE.equals(plato.getDisponible()), plato.getRacionesDisponibles()));
    }
}
