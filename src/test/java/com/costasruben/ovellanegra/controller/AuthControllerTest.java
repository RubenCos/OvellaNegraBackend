package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoDispositivo;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.service.AccesoService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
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
    @MockitoBean private AccesoService accesoService;
    @MockitoBean private com.costasruben.ovellanegra.service.SoporteService soporteService;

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

    // ── Registro de dispositivo y entrada de empleados ──────────

    private static final String DISPOSITIVO = "{\"codigo\":\"OVELLA\",\"pin\":\"1234\",\"nombre\":\"Barra\",\"tipo\":\"TPV\"}";

    @Test
    void registrarDispositivo_conCredencialesBuenas_devuelve201ConSerie() throws Exception {
        when(accesoService.registrarDispositivo(any())).thenReturn(new DispositivoRegistradoDto("tok",
                new DispositivoDto(4L, "Barra", TipoDispositivo.TPV, "TPV1", true, LocalDateTime.now()), "Ovella Negra", "ovella-negra"));

        mockMvc.perform(post("/api/auth/dispositivo").contentType(MediaType.APPLICATION_JSON).content(DISPOSITIVO))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value("tok"))
                .andExpect(jsonPath("$.dispositivo.serie").value("TPV1"));
    }

    @Test
    void registrarDispositivo_conCredencialesMalas_devuelve401() throws Exception {
        when(accesoService.registrarDispositivo(any()))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Código o PIN incorrectos"));

        mockMvc.perform(post("/api/auth/dispositivo").contentType(MediaType.APPLICATION_JSON).content(DISPOSITIVO))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrarDispositivo_sinTipo_devuelve400() throws Exception {
        mockMvc.perform(post("/api/auth/dispositivo").contentType(MediaType.APPLICATION_JSON)
                        .content(DISPOSITIVO.replace(",\"tipo\":\"TPV\"", "")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(accesoService);
    }

    @Test
    void entrarEmpleado_conPinBueno_devuelveToken() throws Exception {
        when(accesoService.entrarConPin(any(), any())).thenReturn(new EmpleadoSesionDto("tok-ana",
                new EmpleadoDto(2L, "Ana", RolEmpleado.CAMARERO, "#7FD1AE", true), "TPV1", 41L));

        mockMvc.perform(post("/api/auth/empleado").contentType(MediaType.APPLICATION_JSON).content("{\"empleadoId\":2,\"pin\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("tok-ana"))
                .andExpect(jsonPath("$.empleado.rol").value("CAMARERO"))
                .andExpect(jsonPath("$.ultimoTicket").value(41));
    }

    @Test
    void entrarEmpleado_bloqueado_devuelve423() throws Exception {
        when(accesoService.entrarConPin(any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.LOCKED, "Demasiados intentos"));

        mockMvc.perform(post("/api/auth/empleado").contentType(MediaType.APPLICATION_JSON).content("{\"empleadoId\":2,\"pin\":\"1234\"}"))
                .andExpect(status().isLocked());
    }

    @Test
    void entrarEmpleado_sinEmpleado_devuelve400() throws Exception {
        mockMvc.perform(post("/api/auth/empleado").contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"1234\"}"))
                .andExpect(status().isBadRequest());
    }
}
