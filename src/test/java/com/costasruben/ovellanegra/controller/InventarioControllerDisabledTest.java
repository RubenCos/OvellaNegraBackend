package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.exception.ModuloDeshabilitadoException;
import com.costasruben.ovellanegra.service.InventarioService;
import com.costasruben.ovellanegra.service.PlatoIngredienteService;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Restaurante sin el módulo de inventario contratado: sus endpoints responden 403 sin tocar el servicio. */
@WebMvcTest({InventarioController.class, PlatoIngredienteController.class})
@AutoConfigureMockMvc(addFilters = false)
class InventarioControllerDisabledTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private InventarioService inventarioService;
    @MockitoBean private PlatoIngredienteService platoIngredienteService;
    @MockitoBean private ModuloInventarioGuard moduloInventario;

    @BeforeEach
    void moduloDesactivado() {
        doThrow(new ModuloDeshabilitadoException("no activo")).when(moduloInventario).exigirHabilitado();
    }

    @Test
    void inventario_conModuloDesactivado_devuelve403() throws Exception {
        mockMvc.perform(get("/api/inventario")).andExpect(status().isForbidden());
        verifyNoInteractions(inventarioService);
    }

    @Test
    void recetas_conModuloDesactivado_devuelve403() throws Exception {
        mockMvc.perform(get("/api/plato-ingredientes/plato/1")).andExpect(status().isForbidden());
        verifyNoInteractions(platoIngredienteService);
    }
}
