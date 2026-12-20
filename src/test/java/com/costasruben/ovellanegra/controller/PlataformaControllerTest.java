package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.service.ZonaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlataformaController.class)
@AutoConfigureMockMvc(addFilters = false)
@TestPropertySource(properties = "plataforma.api-key=clave-test")
class PlataformaControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private RestauranteRepository restauranteRepository;
    @MockitoBean private PasswordEncoder passwordEncoder;
    @MockitoBean private ZonaService zonaService;

    private static final String BODY =
            "{\"nombre\":\"Casa Pepe\",\"slug\":\"casa-pepe\",\"codigo\":\"pepe\",\"pin\":\"1234\",\"inventarioHabilitado\":true}";

    private MockHttpServletRequestBuilder alta(String clave, String body) {
        MockHttpServletRequestBuilder b = post("/api/plataforma/restaurantes").contentType(MediaType.APPLICATION_JSON).content(body);
        return clave == null ? b : b.header("X-Platform-Key", clave);
    }

    @Test
    void crear_conClaveValida_devuelve201() throws Exception {
        when(passwordEncoder.encode("1234")).thenReturn("hash");
        when(restauranteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(alta("clave-test", BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("casa-pepe"))
                .andExpect(jsonPath("$.codigo").value("PEPE"))
                .andExpect(jsonPath("$.inventarioHabilitado").value(true));
        verify(zonaService).crearZonaPorDefecto(any());
    }

    @Test
    void crear_sinClave_devuelve401() throws Exception {
        mockMvc.perform(alta(null, BODY)).andExpect(status().isUnauthorized());
        verify(restauranteRepository, never()).save(any());
    }

    @Test
    void crear_conClaveErronea_devuelve401() throws Exception {
        mockMvc.perform(alta("otra", BODY)).andExpect(status().isUnauthorized());
        verify(restauranteRepository, never()).save(any());
    }

    @Test
    void crear_conSlugDuplicado_devuelve400() throws Exception {
        when(restauranteRepository.existsBySlug("casa-pepe")).thenReturn(true);
        mockMvc.perform(alta("clave-test", BODY)).andExpect(status().isBadRequest());
        verify(restauranteRepository, never()).save(any());
    }

    @Test
    void crear_conSlugInvalido_devuelve400() throws Exception {
        mockMvc.perform(alta("clave-test", BODY.replace("casa-pepe", "Casa Pepe!"))).andExpect(status().isBadRequest());
    }
}
