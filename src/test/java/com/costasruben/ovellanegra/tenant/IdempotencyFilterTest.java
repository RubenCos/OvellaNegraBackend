package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.OperacionIdempotente;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IdempotencyFilterTest {

    private final IdempotenciaStore store = mock(IdempotenciaStore.class);
    private final IdempotencyFilter filtro = new IdempotencyFilter(store);
    private final AtomicInteger llamadas = new AtomicInteger();

    @BeforeEach
    void tenant() {
        TenantContext.set(1L);
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
    }

    private MockHttpServletRequest post(String clave) {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", "/api/comandas");
        if (clave != null) r.addHeader(IdempotencyFilter.CABECERA, clave);
        return r;
    }

    private FilterChain responde(int status, String cuerpo) {
        return (req, res) -> {
            llamadas.incrementAndGet();
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(status);
            res.setContentType("application/json");
            res.getOutputStream().write(cuerpo.getBytes(StandardCharsets.UTF_8));
        };
    }

    private OperacionIdempotente guardada(Integer status, String cuerpo, String ruta) {
        OperacionIdempotente op = new OperacionIdempotente("k1", ruta);
        if (status != null) op.completar(status, "application/json", cuerpo);
        return op;
    }

    @Test
    void primeraVez_procesaYGuardaLaRespuesta() throws Exception {
        when(store.buscar("k1")).thenReturn(Optional.empty());
        when(store.reservar("k1", "/api/comandas")).thenReturn(true);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro.doFilter(post("k1"), res, responde(201, "{\"id\":7}"));

        assertThat(llamadas).hasValue(1);
        assertThat(res.getStatus()).isEqualTo(201);
        assertThat(res.getContentAsString()).isEqualTo("{\"id\":7}");
        verify(store).completar(eq("k1"), eq(201), startsWith("application/json"), eq("{\"id\":7}"));
        verify(store, never()).liberar(any());
    }

    @Test
    void repetida_devuelveLaRespuestaGuardadaSinProcesar() throws Exception {
        when(store.buscar("k1")).thenReturn(Optional.of(guardada(201, "{\"id\":7}", "/api/comandas")));
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro.doFilter(post("k1"), res, responde(201, "{\"id\":8}"));

        assertThat(llamadas).hasValue(0);
        assertThat(res.getStatus()).isEqualTo(201);
        assertThat(res.getContentAsString()).isEqualTo("{\"id\":7}");
        assertThat(res.getHeader(IdempotencyFilter.REPETIDA)).isEqualTo("true");
    }

    @Test
    void enCurso_devuelve409ConRetryAfter() throws Exception {
        when(store.buscar("k1")).thenReturn(Optional.of(guardada(null, null, "/api/comandas")));
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro.doFilter(post("k1"), res, responde(201, "{}"));

        assertThat(llamadas).hasValue(0);
        assertThat(res.getStatus()).isEqualTo(409);
        assertThat(res.getHeader("Retry-After")).isEqualTo("1");
    }

    @Test
    void claveUsadaEnOtraRuta_devuelve422() throws Exception {
        when(store.buscar("k1")).thenReturn(Optional.of(guardada(200, "{}", "/api/cobro/pagar")));
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro.doFilter(post("k1"), res, responde(201, "{}"));

        assertThat(res.getStatus()).isEqualTo(422);
        assertThat(llamadas).hasValue(0);
    }

    @Test
    void respuestaDeError_noSeGuardaYLiberaLaClave() throws Exception {
        when(store.buscar("k1")).thenReturn(Optional.empty());
        when(store.reservar("k1", "/api/comandas")).thenReturn(true);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro.doFilter(post("k1"), res, responde(400, "{\"error\":\"x\"}"));

        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(res.getContentAsString()).isEqualTo("{\"error\":\"x\"}");
        verify(store).liberar("k1");
        verify(store, never()).completar(any(), anyInt(), any(), any());
    }

    @Test
    void sinCabecera_pasaSinTocarNada() throws Exception {
        filtro.doFilter(post(null), new MockHttpServletResponse(), responde(201, "{}"));
        assertThat(llamadas).hasValue(1);
        verifyNoInteractions(store);
    }

    @Test
    void claveDemasiadoLarga_devuelve400() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(post("x".repeat(101)), res, responde(201, "{}"));
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(llamadas).hasValue(0);
    }
}
