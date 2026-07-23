package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.LoginRequest;
import com.costasruben.ovellanegra.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private LoginRequest request(String codigo, String pin) {
        LoginRequest req = new LoginRequest();
        req.setCodigo(codigo);
        req.setPin(pin);
        return req;
    }

    @Test
    void login_conCodigoYPinCorrectos_devuelveToken() throws Exception {
        when(passwordEncoder.matches(any(), any())).thenReturn(true);
        when(jwtService.generarToken("OVELLA")).thenReturn("token-fake");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("ovella", "12345678"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("token-fake"))
                .andExpect(jsonPath("$.restauranteCodigo").value("OVELLA"));
    }

    @Test
    void login_conPinIncorrecto_devuelve401() throws Exception {
        when(passwordEncoder.matches(any(), any())).thenReturn(false);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("OVELLA", "00000000"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_conCodigoIncorrecto_devuelve401() throws Exception {
        // El código no coincide: por cortocircuito ni siquiera se llama a passwordEncoder.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("OTRO", "12345678"))))
                .andExpect(status().isUnauthorized());
    }
}
