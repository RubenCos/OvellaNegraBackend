package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.security.Sesion;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StompTenantInterceptorTest {

    private final JwtService jwt = mock(JwtService.class);
    private final RestauranteRepository repo = mock(RestauranteRepository.class);
    private final EstadoAccesoCache estado = mock(EstadoAccesoCache.class);
    private final StompTenantInterceptor interceptor = new StompTenantInterceptor(jwt, repo, estado, new DispositivosCaidos());

    @BeforeEach
    void todoActivo() {
        when(estado.restauranteActivo(anyLong())).thenReturn(true);
        when(estado.dispositivoActivo(anyLong(), anyLong())).thenReturn(true);
    }

    private Message<byte[]> frame(StompCommand cmd, Map<String, Object> sesion, String destino, String header, String valor) {
        StompHeaderAccessor acc = StompHeaderAccessor.create(cmd);
        acc.setSessionAttributes(sesion);
        if (destino != null) acc.setDestination(destino);
        if (header != null) acc.addNativeHeader(header, valor);
        return MessageBuilder.createMessage(new byte[0], acc.getMessageHeaders());
    }

    private Map<String, Object> sesionPersonal(long rid) {
        Map<String, Object> s = new HashMap<>();
        Claims claims = mock(Claims.class);
        when(jwt.validar("ok")).thenReturn(claims);
        when(jwt.leerSesion(claims)).thenReturn(new Sesion("E", rid, TipoToken.EMPLEADO, 1L, "TPV1", 2L, "Ana", RolEmpleado.CAMARERO));
        interceptor.preSend(frame(StompCommand.CONNECT, s, null, "Authorization", "Bearer ok"), null);
        return s;
    }

    private Map<String, Object> sesionPublica(long rid) {
        Restaurante r = new Restaurante("A", "casa-a", "A", "h", false);
        ReflectionTestUtils.setField(r, "id", rid);
        when(repo.findBySlugAndActivoTrue("casa-a")).thenReturn(Optional.of(r));
        Map<String, Object> s = new HashMap<>();
        interceptor.preSend(frame(StompCommand.CONNECT, s, null, "restaurante", "casa-a"), null);
        return s;
    }

    @Test
    void personal_puedeSuscribirseACocinaDeSuRestaurante() {
        Map<String, Object> s = sesionPersonal(3L);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/3/cocina", null, null), null);
        assertThat(s).containsEntry("rid", 3L);
    }

    @Test
    void personal_noPuedeSuscribirseAOtroRestaurante() {
        Map<String, Object> s = sesionPersonal(3L);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/4/cocina", null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void publica_soloPuedeSuscribirseALaCarta() {
        Map<String, Object> s = sesionPublica(3L);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/3/carta", null, null), null);
        // Con el canal de una mesa vería lo que piden en ella, y su número lo sabe cualquiera.
        for (String canal : java.util.List.of("mesa/7", "cocina", "pedidos"))
            assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/3/" + canal, null, null), null))
                    .isInstanceOf(MessagingException.class);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, sesionPersonal(3L), "/topic/3/pedidos", null, null), null);
    }

    @Test
    void red_soloParaElPersonalDeSuRestaurante() {
        Map<String, Object> personal = sesionPersonal(3L);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, personal, "/topic/3/red", null, null), null);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, personal, "/topic/4/red", null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void sala_soloParaElPersonalDeSuRestaurante() {
        Map<String, Object> personal = sesionPersonal(3L);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, personal, "/topic/3/sala", null, null), null);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, personal, "/topic/4/sala", null, null), null))
                .isInstanceOf(MessagingException.class);
        Map<String, Object> publica = sesionPublica(3L);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, publica, "/topic/3/sala", null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void publica_noPuedeEnviarMensajes() {
        Map<String, Object> s = sesionPublica(3L);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, s, "/app/cocina/confirmar", null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void connect_sinCredenciales_seRechaza() {
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, new HashMap<>(), null, null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void connect_conTokenInvalido_seRechaza() {
        when(jwt.validar("malo")).thenThrow(new MalformedJwtException("x"));
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, new HashMap<>(), null, "Authorization", "Bearer malo"), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void suscripcion_aTopicoDesconocido_seRechaza() {
        Map<String, Object> s = sesionPersonal(3L);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/cocina", null, null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void beforeHandle_fijaElTenantYAfterLoLimpia() {
        Map<String, Object> s = sesionPersonal(3L);
        Message<byte[]> msg = frame(StompCommand.SEND, s, "/app/cocina/confirmar", null, null);
        interceptor.beforeHandle(msg, null, null);
        assertThat(TenantContext.get()).isEqualTo(3L);
        interceptor.afterMessageHandled(msg, null, null, null);
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    void tokenDeDispositivoSinEmpleado_noPuedeConectar() {
        Claims claims = mock(Claims.class);
        when(jwt.validar("disp")).thenReturn(claims);
        when(jwt.leerSesion(claims)).thenReturn(new Sesion("TPV1", 3L, TipoToken.DISPOSITIVO, 1L, "TPV1", null, null, null));
        Map<String, Object> s = new HashMap<>();
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, s, null, "Authorization", "Bearer disp"), null))
                .isInstanceOf(MessagingException.class);
        assertThat(s).doesNotContainKey(StompTenantInterceptor.ATTR_RID);
    }

    @Test
    void tokenDePlataforma_noPuedeConectar() {
        Claims claims = mock(Claims.class);
        when(jwt.validar("plat")).thenReturn(claims);
        when(jwt.leerSesion(claims)).thenReturn(new Sesion("admin", null, TipoToken.PLATAFORMA, null, null, null, null, null));
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, new HashMap<>(), null, "Authorization", "Bearer plat"), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void restauranteSuspendido_noConectaNiSeSuscribeNiEnvia() {
        Map<String, Object> s = sesionPersonal(3L);
        when(estado.restauranteActivo(3L)).thenReturn(false);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, s, "/topic/3/cocina", null, null), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, s, "/app/cocina/confirmar", null, null), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> sesionPersonal(3L)).isInstanceOf(MessagingException.class);
    }

    @Test
    void dispositivoRevocado_noPuedeConectar() {
        when(estado.dispositivoActivo(3L, 1L)).thenReturn(false);
        assertThatThrownBy(() -> sesionPersonal(3L)).isInstanceOf(MessagingException.class);
    }
}
