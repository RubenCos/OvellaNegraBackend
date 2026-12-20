package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantFilterTest {

    private final RestauranteRepository repo = mock(RestauranteRepository.class);
    private final TenantFilter filter = new TenantFilter(repo);

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    /** Ejecuta el filtro y devuelve el tenant que vio el resto de la cadena. */
    private Long tenantVisto(MockHttpServletRequest req, MockHttpServletResponse res) throws Exception {
        AtomicReference<Long> visto = new AtomicReference<>();
        filter.doFilter(req, res, (rq, rs) -> visto.set(TenantContext.get()));
        return visto.get();
    }

    @Test
    void rutaPublica_conSlugExistente_fijaElRestauranteYLoLimpiaAlAcabar() throws Exception {
        Restaurante r = new Restaurante("A", "casa-a", "A", "h", false);
        ReflectionTestUtils.setField(r, "id", 5L);
        when(repo.findBySlugAndActivoTrue("casa-a")).thenReturn(Optional.of(r));

        assertThat(tenantVisto(new MockHttpServletRequest("GET", "/api/public/casa-a/carta"), new MockHttpServletResponse()))
                .isEqualTo(5L);
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    void rutaPublica_conSlugInexistente_devuelve404SinSeguirLaCadena() throws Exception {
        when(repo.findBySlugAndActivoTrue("nadie")).thenReturn(Optional.empty());
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<Boolean> siguio = new AtomicReference<>(false);

        filter.doFilter(new MockHttpServletRequest("GET", "/api/public/nadie/carta"), res, (rq, rs) -> siguio.set(true));

        assertThat(res.getStatus()).isEqualTo(404);
        assertThat(siguio.get()).isFalse();
    }

    @Test
    void rutaPrivada_conJwt_usaElRestauranteDelToken() throws Exception {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken("A", null, List.of());
        auth.setDetails(9L);
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertThat(tenantVisto(new MockHttpServletRequest("GET", "/api/mesas"), new MockHttpServletResponse())).isEqualTo(9L);
    }

    @Test
    void rutaPrivada_sinJwt_noFijaRestaurante() throws Exception {
        assertThat(tenantVisto(new MockHttpServletRequest("GET", "/api/mesas"), new MockHttpServletResponse())).isNull();
    }
}
