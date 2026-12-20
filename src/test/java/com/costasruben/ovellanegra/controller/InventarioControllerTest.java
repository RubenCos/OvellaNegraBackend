package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.entities.Inventario;
import com.costasruben.ovellanegra.service.InventarioService;
import jakarta.persistence.EntityNotFoundException;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(InventarioController.class)
@AutoConfigureMockMvc(addFilters = false)
class InventarioControllerTest {

    // Sin stub: exigirHabilitado() no lanza, es decir, el restaurante tiene el módulo activo.
    @MockitoBean
    private ModuloInventarioGuard moduloInventario;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventarioService inventarioService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Inventario inventario() {
        return Inventario.builder()
                .id(1L)
                .nombreIngrediente("Harina")
                .cantidad(new BigDecimal("25.000"))
                .unidad("kg")
                .stockMinimo(new BigDecimal("5.000"))
                .build();
    }

    @Test
    void listar_devuelveTodoElInventario() throws Exception {
        when(inventarioService.listarTodo()).thenReturn(List.of(inventario()));

        mockMvc.perform(get("/api/inventario"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombreIngrediente").value("Harina"));
    }

    @Test
    void stockBajo_devuelveIngredientesPorDebajoDelMinimo() throws Exception {
        when(inventarioService.listarStockBajo()).thenReturn(List.of(inventario()));

        mockMvc.perform(get("/api/inventario/stock-bajo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void getById_devuelveIngredienteExistente() throws Exception {
        when(inventarioService.obtenerPorId(1L)).thenReturn(inventario());

        mockMvc.perform(get("/api/inventario/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unidad").value("kg"));
    }

    @Test
    void getById_ingredienteInexistente_devuelve404() throws Exception {
        when(inventarioService.obtenerPorId(99L)).thenThrow(new EntityNotFoundException("No encontrado: 99"));

        mockMvc.perform(get("/api/inventario/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void crear_devuelve201ConIngredienteCreado() throws Exception {
        Inventario request = inventario();
        request.setId(null);
        when(inventarioService.crear(any())).thenReturn(inventario());

        mockMvc.perform(post("/api/inventario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void actualizar_devuelveIngredienteActualizado() throws Exception {
        Inventario actualizado = inventario();
        actualizado.setCantidad(new BigDecimal("30.000"));
        when(inventarioService.actualizar(eq(1L), any())).thenReturn(actualizado);

        mockMvc.perform(put("/api/inventario/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(actualizado)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cantidad").value(30.000));
    }

    @Test
    void eliminar_devuelve204() throws Exception {
        mockMvc.perform(delete("/api/inventario/1"))
                .andExpect(status().isNoContent());

        verify(inventarioService).eliminar(1L);
    }

    @Test
    void reponer_sumaCantidadAlStock() throws Exception {
        Inventario repuesto = inventario();
        repuesto.setCantidad(new BigDecimal("30.000"));
        // El body llega como Map<String,Object>; el controlador reconstruye el
        // BigDecimal desde Double.toString(), lo que cambia la escala
        // (5.000 -> 5.0). Se compara por valor, no por igualdad estricta de escala.
        when(inventarioService.reponer(eq(1L), argThat(bd -> bd.compareTo(new BigDecimal("5.000")) == 0)))
                .thenReturn(repuesto);

        mockMvc.perform(patch("/api/inventario/1/reponer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cantidad\":5.000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cantidad").value(30.000));
    }
}
