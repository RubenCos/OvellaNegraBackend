package com.costasruben.ovellanegra.tenant;

import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Los dispositivos a los que se les ha cortado el canal en vivo sin despedirse: puede que estén cobrando sin internet.
 * Quien sale con «Salir» se despide y no cuenta. En memoria: vale mientras haya un solo proceso.
 */
@Component
public class DispositivosCaidos {

    static final String ATTR_DISPOSITIVO = "dispositivo";

    /** Las conexiones abiertas de cada dispositivo: al reconectar, la nueva llega antes de que caduque la vieja. */
    private final Map<Long, Set<String>> abiertas = new HashMap<>();
    private final Map<Long, LocalDateTime> caidos = new HashMap<>();

    synchronized void conecta(Long dispositivoId, String sesion) {
        abiertas.computeIfAbsent(dispositivoId, k -> new HashSet<>()).add(sesion);
        caidos.remove(dispositivoId);
    }

    @EventListener
    public void alCerrarse(SessionDisconnectEvent e) {
        Map<String, Object> atributos = StompHeaderAccessor.wrap(e.getMessage()).getSessionAttributes();
        if (atributos != null && atributos.get(ATTR_DISPOSITIVO) instanceof Long id)
            cierra(id, e.getSessionId(), seDespide(e.getCloseStatus()));
    }

    /** Con «Salir», o al cerrar la aplicación: si ha podido avisar es que había red. */
    static boolean seDespide(CloseStatus motivo) {
        return motivo.equalsCode(CloseStatus.NORMAL) || motivo.equalsCode(CloseStatus.GOING_AWAY);
    }

    /** Ha vuelto la red en la pantalla del PIN: sin nadie dentro no abre el canal, pero sí hace peticiones. */
    public synchronized void vuelve(Long dispositivoId) {
        caidos.remove(dispositivoId);
    }

    synchronized void cierra(Long dispositivoId, String sesion, boolean seDespide) {
        Set<String> suyas = abiertas.getOrDefault(dispositivoId, Set.of());
        if (!suyas.remove(sesion) || !suyas.isEmpty()) return;
        abiertas.remove(dispositivoId);
        if (!seDespide) caidos.put(dispositivoId, LocalDateTime.now());
    }

    /** Desde cuándo está caído cada uno. */
    public synchronized Map<Long, LocalDateTime> desde() {
        return Map.copyOf(caidos);
    }
}
