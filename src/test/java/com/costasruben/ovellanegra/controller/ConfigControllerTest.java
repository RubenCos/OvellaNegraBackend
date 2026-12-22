package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CajaConfigDto;
import com.costasruben.ovellanegra.service.CajaService;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConfigController.class)
@AutoConfigureMockMvc(addFilters = false)
class ConfigControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private RestauranteRepository restauranteRepository;
    @MockitoBean private CajaService cajaService;
    @MockitoBean private com.costasruben.ovellanegra.service.PedidoMesaService pedidoMesaService;
    @MockitoBean private com.costasruben.ovellanegra.service.MarcaService marcaService;
    @MockitoBean private com.costasruben.ovellanegra.service.AccesoService accesoService;
    @MockitoBean private com.costasruben.ovellanegra.service.SoporteService soporteService;

    @BeforeEach
    void fijarRestaurante() { TenantContext.set(1L); }

    @AfterEach
    void limpiar() { TenantContext.clear(); }

    private Restaurante restaurante(boolean inventario) {
        return new Restaurante("R", "r", "R", "hash", inventario);
    }

    @Test
    void modules_conInventarioContratado_devuelveTrue() throws Exception {
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(restaurante(true)));
        mockMvc.perform(get("/api/config/modules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventario").value(true));
    }

    @Test
    void modules_sinInventario_devuelveFalse() throws Exception {
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(restaurante(false)));
        mockMvc.perform(get("/api/config/modules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventario").value(false));
    }

    @Test
    void elRestauranteYaNoPuedeCambiarSusModulos() throws Exception {
        mockMvc.perform(patch("/api/config/modules").contentType(MediaType.APPLICATION_JSON).content("{\"inventario\":true}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void modules_restauranteInexistente_devuelve404() throws Exception {
        when(restauranteRepository.findById(1L)).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/config/modules")).andExpect(status().isNotFound());
    }

    @Test
    void caja_devuelveElArqueoCiego() throws Exception {
        when(cajaService.obtenerConfig()).thenReturn(new CajaConfigDto(true));
        mockMvc.perform(get("/api/config/caja"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.arqueoCiego").value(true));
    }

    @Test
    void caja_guardaElArqueoCiego() throws Exception {
        when(cajaService.guardarConfig(any())).thenAnswer(i -> i.getArgument(0));
        mockMvc.perform(patch("/api/config/caja").contentType(MediaType.APPLICATION_JSON).content("{\"arqueoCiego\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.arqueoCiego").value(false));
    }

    @Test
    void caja_sinValor_devuelve400() throws Exception {
        mockMvc.perform(patch("/api/config/caja").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verify(cajaService, never()).guardarConfig(any());
    }

    @Test
    void fiscal_devuelveLosDatosDelEmisorYLaUrlDelQr() throws Exception {
        Restaurante r = restaurante(false);
        r.cambiarDatosFiscales("B12345674", "Casa R SL", "Rúa Nova 1");
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(r));
        mockMvc.perform(get("/api/config/fiscal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nif").value("B12345674"))
                .andExpect(jsonPath("$.razonSocial").value("Casa R SL"))
                .andExpect(jsonPath("$.urlQr").value("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"));
    }

    @Test
    void fiscal_sinNif_devuelveNifNulo() throws Exception {
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(restaurante(false)));
        mockMvc.perform(get("/api/config/fiscal"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nif").doesNotExist());
    }
}
