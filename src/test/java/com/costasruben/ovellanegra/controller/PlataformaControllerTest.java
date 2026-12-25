package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.service.PlataformaService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlataformaController.class)
@AutoConfigureMockMvc(addFilters = false)
class PlataformaControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private PlataformaService plataformaService;
    @MockitoBean private com.costasruben.ovellanegra.verifactu.VerifactuService verifactuService;
    @MockitoBean private com.costasruben.ovellanegra.service.SoporteService soporteService;

    private static final String ALTA =
            "{\"nombre\":\"Casa Pepe\",\"slug\":\"casa-pepe\",\"codigo\":\"pepe\",\"pin\":\"1234\",\"inventarioHabilitado\":true}";

    private static RestauranteDto casaPepe(boolean activo) {
        return new RestauranteDto(1L, "Casa Pepe", "casa-pepe", "PEPE", true, activo, LocalDateTime.now(),
                activo ? null : LocalDateTime.now(), activo ? null : "Impago", 2, 5, null, "B12345674", "Casa Pepe SL", "Rúa Nova 1", false, null);
    }

    @Test
    void login_correcto_devuelveToken() throws Exception {
        when(plataformaService.login(any())).thenReturn(new TokenDto("jwt"));
        mockMvc.perform(post("/api/plataforma/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"op\",\"password\":\"secreta\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("jwt"));
    }

    @Test
    void login_sinPassword_devuelve400() throws Exception {
        mockMvc.perform(post("/api/plataforma/login").contentType(MediaType.APPLICATION_JSON).content("{\"usuario\":\"op\"}"))
                .andExpect(status().isBadRequest());
        verify(plataformaService, never()).login(any());
    }

    @Test
    void login_incorrectoOBloqueado_propagaElEstado() throws Exception {
        when(plataformaService.login(any()))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "mal"))
                .thenThrow(new ResponseStatusException(HttpStatus.LOCKED, "bloqueado"));
        String body = "{\"usuario\":\"op\",\"password\":\"x\"}";
        mockMvc.perform(post("/api/plataforma/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/plataforma/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isLocked());
    }

    @Test
    void crear_devuelve201() throws Exception {
        when(plataformaService.crear(any())).thenReturn(casaPepe(true));
        mockMvc.perform(post("/api/plataforma/restaurantes").contentType(MediaType.APPLICATION_JSON).content(ALTA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("casa-pepe"));
    }

    @Test
    void crear_conSlugInvalido_devuelve400() throws Exception {
        mockMvc.perform(post("/api/plataforma/restaurantes").contentType(MediaType.APPLICATION_JSON)
                        .content(ALTA.replace("casa-pepe", "Casa Pepe!")))
                .andExpect(status().isBadRequest());
        verify(plataformaService, never()).crear(any());
    }

    @Test
    void crear_conSlugDuplicado_devuelve400() throws Exception {
        when(plataformaService.crear(any())).thenThrow(new RestauranteException("Ya existe"));
        mockMvc.perform(post("/api/plataforma/restaurantes").contentType(MediaType.APPLICATION_JSON).content(ALTA))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listar_yDetalle() throws Exception {
        when(plataformaService.listar()).thenReturn(List.of(casaPepe(true)));
        when(plataformaService.detalle(1L)).thenReturn(new RestauranteDetalleDto(casaPepe(true), List.of(), List.of()));
        mockMvc.perform(get("/api/plataforma/restaurantes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dispositivosActivos").value(2))
                .andExpect(jsonPath("$[0].empleadosActivos").value(5));
        mockMvc.perform(get("/api/plataforma/restaurantes/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurante.nombre").value("Casa Pepe"))
                .andExpect(jsonPath("$.dispositivos").isArray());
    }

    @Test
    void detalle_deRestauranteInexistente_devuelve404() throws Exception {
        when(plataformaService.detalle(9L)).thenThrow(new EntityNotFoundException("no"));
        mockMvc.perform(get("/api/plataforma/restaurantes/9")).andExpect(status().isNotFound());
    }

    @Test
    void suspender_conMotivo_yReactivar() throws Exception {
        when(plataformaService.suspender(1L, "Impago")).thenReturn(casaPepe(false));
        when(plataformaService.reactivar(1L)).thenReturn(casaPepe(true));
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/suspension").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Impago\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(false))
                .andExpect(jsonPath("$.motivoSuspension").value("Impago"));
        mockMvc.perform(delete("/api/plataforma/restaurantes/1/suspension"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(true));
    }

    @Test
    void suspender_sinMotivo_devuelve400() throws Exception {
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/suspension").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"  \"}"))
                .andExpect(status().isBadRequest());
        verify(plataformaService, never()).suspender(any(), any());
    }

    @Test
    void pin_modulosYDispositivo() throws Exception {
        when(plataformaService.restablecerPin(1L, null)).thenReturn(new PinGeneradoDto("482913"));
        when(plataformaService.cambiarModulos(eq(1L), any())).thenReturn(new ModulosConfigDto(false));
        when(plataformaService.activarDispositivo(1L, 4L, false)).thenReturn(
                new DispositivoDto(4L, "Barra", com.costasruben.ovellanegra.enums.TipoDispositivo.TPV, "TPV1", false, LocalDateTime.now()));
        mockMvc.perform(post("/api/plataforma/restaurantes/1/pin"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pin").value("482913"));
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/modulos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inventario\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inventario").value(false));
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/dispositivos/4").param("activo", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activo").value(false));
    }

    @Test
    void dispositivo_sinParametroActivo_devuelve400() throws Exception {
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/dispositivos/4")).andExpect(status().isBadRequest());
    }

    @Test
    void fiscal_valido_yIncompleto() throws Exception {
        when(plataformaService.cambiarDatosFiscales(eq(1L), any())).thenReturn(casaPepe(true));
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/fiscal").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nif\":\"B12345674\",\"razonSocial\":\"Casa Pepe SL\",\"domicilio\":\"Rúa Nova 1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nif").value("B12345674"));
        mockMvc.perform(patch("/api/plataforma/restaurantes/1/fiscal").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nif\":\"B12345674\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reenviar_devuelveElResumen_yElMotivoSiNoSePuede() throws Exception {
        when(verifactuService.reenviar(1L, 8L, true)).thenReturn(new VerifactuResumenDto(true, true, 1, 0, 0, 1, List.of(), List.of()));
        mockMvc.perform(post("/api/plataforma/restaurantes/1/verifactu/8/reenviar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noCensado\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendientes").value(1));
        when(verifactuService.reenviar(1L, 9L, false))
                .thenThrow(new com.costasruben.ovellanegra.exception.RestauranteException("Este registro aún está pendiente"));
        mockMvc.perform(post("/api/plataforma/restaurantes/1/verifactu/9/reenviar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noCensado\":false}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Este registro aún está pendiente"));
    }

    @Test
    void verifactu_devuelveElResumen() throws Exception {
        when(verifactuService.resumen(1L)).thenReturn(new VerifactuResumenDto(true, false, 3, 10, 0, 1, List.of(), List.of()));
        mockMvc.perform(get("/api/plataforma/restaurantes/1/verifactu"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendientes").value(3))
                .andExpect(jsonPath("$.rechazados").value(1));
    }
}
