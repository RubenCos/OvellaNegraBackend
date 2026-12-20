package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.entities.Inventario;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.PlatoIngrediente;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.service.PlatoIngredienteService;
import com.costasruben.ovellanegra.tenant.ModuloInventarioGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PlatoIngredienteController.class)
@AutoConfigureMockMvc(addFilters = false)
class PlatoIngredienteControllerTest {

    // Sin stub: exigirHabilitado() no lanza, es decir, el restaurante tiene el módulo activo.
    @MockitoBean
    private ModuloInventarioGuard moduloInventario;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlatoIngredienteService service;

    private PlatoIngrediente platoIngrediente() {
        Plato plato = Plato.builder().id(1L).nombre("Tortilla").precio(new BigDecimal("8.50"))
                .categoria(CategoriaPlato.ENTRANTE).build();
        Inventario ingrediente = Inventario.builder().id(3L).nombreIngrediente("Huevo")
                .cantidad(new BigDecimal("50")).unidad("unidad").stockMinimo(new BigDecimal("10")).build();
        return PlatoIngrediente.builder().id(1L).plato(plato).ingrediente(ingrediente)
                .cantidadUsada(new BigDecimal("0.200")).build();
    }

    @Test
    void listarPorPlato_devuelveIngredientesDelPlato() throws Exception {
        when(service.listarPorPlato(1L)).thenReturn(List.of(platoIngrediente()));

        mockMvc.perform(get("/api/plato-ingredientes/plato/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].cantidadUsada").value(0.200));
    }

    @Test
    void asignar_devuelve201ConAsignacionCreada() throws Exception {
        // El body llega como Map<String,Object>; el controlador reconstruye el
        // BigDecimal desde Double.toString(), lo que cambia la escala
        // (0.200 -> 0.2). Se compara por valor, no por igualdad estricta de escala.
        when(service.asignar(eq(1L), eq(3L), argThat(bd -> bd.compareTo(new BigDecimal("0.200")) == 0)))
                .thenReturn(platoIngrediente());

        String body = "{\"platoId\":1,\"ingredienteId\":3,\"cantidadUsada\":0.200}";

        mockMvc.perform(post("/api/plato-ingredientes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void actualizar_devuelveAsignacionActualizada() throws Exception {
        PlatoIngrediente actualizado = platoIngrediente();
        actualizado.setCantidadUsada(new BigDecimal("0.150"));
        when(service.actualizar(eq(1L), argThat(bd -> bd.compareTo(new BigDecimal("0.150")) == 0)))
                .thenReturn(actualizado);

        String body = "{\"cantidadUsada\":0.150}";

        mockMvc.perform(patch("/api/plato-ingredientes/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cantidadUsada").value(0.150));
    }

    @Test
    void eliminar_devuelve204() throws Exception {
        mockMvc.perform(delete("/api/plato-ingredientes/1"))
                .andExpect(status().isNoContent());

        verify(service).eliminar(1L);
    }
}
