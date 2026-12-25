package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.security.Sesion;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Aísla los restaurantes en el WebSocket.
 * <ul>
 *   <li>CONNECT con {@code Authorization: Bearer <jwt>} → sesión de personal del restaurante del token.</li>
 *   <li>CONNECT con {@code restaurante: <slug>} → sesión pública (carta en mesa) de ese restaurante.</li>
 *   <li>SUBSCRIBE solo a /topic/{rid}/... del propio restaurante; las públicas, solo a /carta.</li>
 *   <li>SEND (a /app/...) solo desde sesiones de personal.</li>
 *   <li>Un restaurante suspendido no conecta, ni se suscribe, ni envía. Las suscripciones
 *       ya abiertas siguen recibiendo hasta que el cliente reconecte.</li>
 * </ul>
 * Además fija {@link TenantContext} en el hilo que procesa cada mensaje.
 */
@Component
public class StompTenantInterceptor implements ExecutorChannelInterceptor {

    static final String ATTR_RID = "rid";
    static final String ATTR_PUBLICA = "publica";
    private static final Pattern TOPICO = Pattern.compile("^/topic/(\\d+)/(cocina|sala|carta|pedidos|red|mesa/\\d+)$");

    private final JwtService jwtService;
    private final RestauranteRepository restauranteRepository;
    private final EstadoAccesoCache estadoAcceso;
    private final DispositivosCaidos caidos;

    public StompTenantInterceptor(JwtService jwtService, RestauranteRepository restauranteRepository,
                                  EstadoAccesoCache estadoAcceso, DispositivosCaidos caidos) {
        this.jwtService = jwtService;
        this.restauranteRepository = restauranteRepository;
        this.estadoAcceso = estadoAcceso;
        this.caidos = caidos;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor acc = StompHeaderAccessor.wrap(message);
        StompCommand cmd = acc.getCommand();
        if (cmd == null) return message;
        Map<String, Object> sesion = acc.getSessionAttributes();
        switch (cmd) {
            case CONNECT -> conectar(acc, sesion);
            case SUBSCRIBE -> {
                autorizarSuscripcion(acc.getDestination(), sesion);
                exigirActivo(sesion);
            }
            case SEND -> {
                if (sesion == null || !Boolean.FALSE.equals(sesion.get(ATTR_PUBLICA)))
                    throw new MessagingException("Solo el personal puede enviar mensajes");
                exigirActivo(sesion);
            }
            default -> { }
        }
        return message;
    }

    private void conectar(StompHeaderAccessor acc, Map<String, Object> sesion) {
        if (sesion == null) throw new MessagingException("Sesión WebSocket sin atributos");
        String auth = acc.getFirstNativeHeader("Authorization");
        String slug = acc.getFirstNativeHeader("restaurante");
        if (auth != null && auth.startsWith("Bearer ")) {
            Sesion token;
            try {
                token = jwtService.leerSesion(jwtService.validar(auth.substring(7)));
            } catch (Exception e) {
                throw new MessagingException("Token inválido");
            }
            // Un dispositivo sin empleado dentro no ve comandas: primero hay que entrar con PIN.
            if (token.tipo() == TipoToken.DISPOSITIVO)
                throw new MessagingException("Entra con un empleado antes de conectarte");
            if (token.tipo() == TipoToken.PLATAFORMA)
                throw new MessagingException("La plataforma no se conecta al WebSocket de un restaurante");
            if (token.tipo() == TipoToken.PROPIETARIO)
                throw new MessagingException("Elige antes un establecimiento");
            if (token.propietarioId() != null && !estadoAcceso.propietarioVigente(token.propietarioId(), token.restauranteId()))
                throw new MessagingException("Ya no tienes acceso a este establecimiento");
            if (!estadoAcceso.restauranteActivo(token.restauranteId()))
                throw new MessagingException("Restaurante suspendido");
            if (token.dispositivoId() != null && !estadoAcceso.dispositivoActivo(token.restauranteId(), token.dispositivoId()))
                throw new MessagingException("Dispositivo revocado");
            sesion.put(ATTR_RID, token.restauranteId());
            sesion.put(ATTR_PUBLICA, false);
            if (token.dispositivoId() != null) {
                sesion.put(DispositivosCaidos.ATTR_DISPOSITIVO, token.dispositivoId());
                caidos.conecta(token.dispositivoId(), acc.getSessionId());
            }
        } else if (slug != null) {
            Long rid = restauranteRepository.findBySlugAndActivoTrue(slug)
                    .map(r -> r.getId())
                    .orElseThrow(() -> new MessagingException("Restaurante no encontrado"));
            sesion.put(ATTR_RID, rid);
            sesion.put(ATTR_PUBLICA, true);
        } else {
            throw new MessagingException("Falta token o restaurante");
        }
    }

    private void autorizarSuscripcion(String destino, Map<String, Object> sesion) {
        Matcher m = destino == null ? null : TOPICO.matcher(destino);
        if (m == null || !m.matches() || sesion == null || sesion.get(ATTR_RID) == null)
            throw new MessagingException("Suscripción no permitida: " + destino);
        if (!sesion.get(ATTR_RID).equals(Long.valueOf(m.group(1))))
            throw new MessagingException("Suscripción a otro restaurante: " + destino);
        String canal = m.group(2);
        // Sin login solo se ven los cambios de la carta: lo de una mesa lo vería cualquiera que supiera su número.
        if (Boolean.TRUE.equals(sesion.get(ATTR_PUBLICA)) && !canal.equals("carta"))
            throw new MessagingException("La carta pública no puede suscribirse a " + canal);
    }

    private void exigirActivo(Map<String, Object> sesion) {
        if (sesion.get(ATTR_RID) instanceof Long rid && !estadoAcceso.restauranteActivo(rid))
            throw new MessagingException("Restaurante suspendido");
    }

    @Override
    public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
        Map<String, Object> sesion = StompHeaderAccessor.wrap(message).getSessionAttributes();
        if (sesion != null && sesion.get(ATTR_RID) instanceof Long rid) TenantContext.set(rid);
        return message;
    }

    @Override
    public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
        TenantContext.clear();
    }
}
