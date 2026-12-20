package com.costasruben.ovellanegra.controller;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
    void actualizar_activaElInventarioDelRestaurante() throws Exception {
        Restaurante r = restaurante(false);
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(r));
        when(restauranteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(patch("/api/config/modules").contentType(MediaType.APPLICATION_JSON).content("{\"inventario\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventario").value(true));
        assertThat(r.isInventarioHabilitado()).isTrue();
    }

    @Test
    void modules_restauranteInexistente_devuelve404() throws Exception {
        when(restauranteRepository.findById(1L)).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/config/modules")).andExpect(status().isNotFound());
    }
}
