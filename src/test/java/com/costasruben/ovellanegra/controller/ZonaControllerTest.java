package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ZonaDto;
import com.costasruben.ovellanegra.service.ZonaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ZonaController.class)
@AutoConfigureMockMvc(addFilters = false)
class ZonaControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private ZonaService zonaService;

    private static final String MESA = "{\"numero\":1,\"capacidad\":4,\"forma\":\"REDONDA\",\"posX\":10,\"posY\":20}";

    @Test
    void listar_devuelveZonasConMesas() throws Exception {
        when(zonaService.listar()).thenReturn(List.of(new ZonaDto(1L, "Salón", 0, null, List.of())));
        mockMvc.perform(get("/api/zonas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Salón"));
    }

    @Test
    void crear_sinNombre_devuelve400() throws Exception {
        mockMvc.perform(post("/api/zonas").contentType(MediaType.APPLICATION_JSON).content("{\"nombre\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(zonaService);
    }

    @Test
    void guardarPlano_valido_devuelveLaZona() throws Exception {
        when(zonaService.guardarPlano(eq(1L), any())).thenReturn(new ZonaDto(1L, "Salón", 0, null, List.of()));
        mockMvc.perform(put("/api/zonas/1/mesas").contentType(MediaType.APPLICATION_JSON).content("[" + MESA + "]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void guardarPlano_conPosicionFueraDelLienzo_devuelve400() throws Exception {
        mockMvc.perform(put("/api/zonas/1/mesas").contentType(MediaType.APPLICATION_JSON)
                        .content("[" + MESA.replace("\"posX\":10", "\"posX\":150") + "]"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(zonaService);
    }

    @Test
    void guardarPlano_quitandoMesaConHistorial_devuelve409() throws Exception {
        when(zonaService.guardarPlano(eq(1L), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "La mesa 1 tiene pedidos"));
        mockMvc.perform(put("/api/zonas/1/mesas").contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isConflict());
    }

    @Test
    void borrar_devuelve204() throws Exception {
        mockMvc.perform(delete("/api/zonas/1")).andExpect(status().isNoContent());
        verify(zonaService).borrar(1L);
    }
}
