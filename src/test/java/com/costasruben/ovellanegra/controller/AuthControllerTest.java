package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private PasswordEncoder passwordEncoder;
    @MockitoBean private RestauranteRepository restauranteRepository;

    private static String body(String codigo, String pin) {
        return "{\"codigo\":\"" + codigo + "\",\"pin\":\"" + pin + "\"}";
    }

    private Restaurante ovella() {
        Restaurante r = new Restaurante("Ovella Negra", "ovella-negra", "OVELLA", "hash", false);
        ReflectionTestUtils.setField(r, "id", 1L);
        return r;
    }

    @Test
    void login_conCodigoYPinCorrectos_devuelveTokenConRestaurante() throws Exception {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("ovella")).thenReturn(Optional.of(ovella()));
        when(passwordEncoder.matches("12345678", "hash")).thenReturn(true);
        when(jwtService.generarToken("OVELLA", 1L)).thenReturn("token-fake");

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("ovella", "12345678")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("token-fake"))
                .andExpect(jsonPath("$.restauranteCodigo").value("OVELLA"))
                .andExpect(jsonPath("$.slug").value("ovella-negra"));
    }

    @Test
    void login_conPinIncorrecto_devuelve401() throws Exception {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("OVELLA")).thenReturn(Optional.of(ovella()));
        when(passwordEncoder.matches(any(), any())).thenReturn(false);

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("OVELLA", "00000000")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(jwtService);
    }

    @Test
    void login_conCodigoInexistente_devuelve401() throws Exception {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("OTRO")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("OTRO", "12345678")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(passwordEncoder, jwtService);
    }

    @Test
    void login_sinPin_devuelve400() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"codigo\":\"OVELLA\"}"))
                .andExpect(status().isBadRequest());
    }
}
