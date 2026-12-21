package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.CrearComandaRequest;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.service.ComandaService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;


import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CocinaController.class)
@AutoConfigureMockMvc(addFilters = false)
class CocinaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ComandaService comandaService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private ComandaDto comandaDto() {
        ComandaDto dto = new ComandaDto();
        dto.setId(1L);
        dto.setMesaId(10L);
        dto.setMesaNumero(5);
        dto.setFechaHora(LocalDateTime.now());
        dto.setEstado(EstadoComanda.PENDIENTE);
        dto.setLineas(List.of());
        return dto;
    }

    @Test
    void crear_conDatosValidos_devuelve201() throws Exception {
        when(comandaService.crearComanda(any())).thenReturn(comandaDto());

        CrearComandaRequest.LineaRequest linea = new CrearComandaRequest.LineaRequest();
        linea.setPlatoId(3L);
        linea.setCantidad(2);
        CrearComandaRequest request = new CrearComandaRequest();
        request.setMesaId(10L);
        request.setLineas(List.of(linea));

        mockMvc.perform(post("/api/comandas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mesaNumero").value(5));
    }

    @Test
    void crear_sinMesaNiLineas_devuelve400ConCampos() throws Exception {
        mockMvc.perform(post("/api/comandas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.mesaId").exists())
                .andExpect(jsonPath("$.campos.lineas").exists());

        verify(comandaService, never()).crearComanda(any());
    }

    @Test
    void getActivas_devuelveComandasActivas() throws Exception {
        when(comandaService.obtenerComandasActivas()).thenReturn(List.of(comandaDto()));

        mockMvc.perform(get("/api/comandas/activas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void getPorMesa_devuelveComandasDeLaMesa() throws Exception {
        when(comandaService.obtenerPorMesa(10L)).thenReturn(List.of(comandaDto()));

        mockMvc.perform(get("/api/comandas/mesa/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].mesaId").value(10));
    }

    @Test
    void getById_devuelveComandaExistente() throws Exception {
        when(comandaService.obtenerPorId(1L)).thenReturn(comandaDto());

        mockMvc.perform(get("/api/comandas/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"));
    }

    @Test
    void getById_comandaInexistente_devuelve404() throws Exception {
        when(comandaService.obtenerPorId(99L)).thenThrow(new EntityNotFoundException("Comanda no encontrada: 99"));

        mockMvc.perform(get("/api/comandas/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cambiarEstado_devuelveComandaActualizada() throws Exception {
        ComandaDto entregada = comandaDto();
        entregada.setEstado(EstadoComanda.ENTREGADO);
        when(comandaService.cambiarEstado(1L, EstadoComanda.ENTREGADO)).thenReturn(entregada);

        mockMvc.perform(patch("/api/comandas/1/estado").param("estado", "ENTREGADO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ENTREGADO"));
    }

    @Test
    void entregarLineasResponsable_devuelveComandaActualizada() throws Exception {
        when(comandaService.entregarLineasResponsable(1L, Responsable.BARRA)).thenReturn(comandaDto());

        mockMvc.perform(patch("/api/comandas/1/entregar").param("responsable", "BARRA"))
                .andExpect(status().isOk());

        verify(comandaService).entregarLineasResponsable(1L, Responsable.BARRA);
    }

    @Test
    void cambiarEstadoLinea_devuelveComandaConLineaActualizada() throws Exception {
        when(comandaService.cambiarEstadoLinea(1L, 7L, EstadoLinea.LISTA)).thenReturn(comandaDto());

        mockMvc.perform(patch("/api/comandas/1/lineas/7/estado").param("estado", "LISTA"))
                .andExpect(status().isOk());

        verify(comandaService).cambiarEstadoLinea(1L, 7L, EstadoLinea.LISTA);
    }

    @Test
    void cambiarEstadoLinea_lineaInexistente_devuelve404() throws Exception {
        when(comandaService.cambiarEstadoLinea(1L, 99L, EstadoLinea.LISTA))
                .thenThrow(new EntityNotFoundException("Línea no encontrada: 99"));

        mockMvc.perform(patch("/api/comandas/1/lineas/99/estado").param("estado", "LISTA"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cambiarEstadoLinea_sinEstado_devuelve400() throws Exception {
        mockMvc.perform(patch("/api/comandas/1/lineas/7/estado"))
                .andExpect(status().isBadRequest());

        verify(comandaService, never()).cambiarEstadoLinea(anyLong(), anyLong(), any());
    }

    @Test
    void cambiarEstadoLinea_estadoInvalido_devuelve400() throws Exception {
        mockMvc.perform(patch("/api/comandas/1/lineas/7/estado").param("estado", "NO_EXISTE"))
                .andExpect(status().isBadRequest());

        verify(comandaService, never()).cambiarEstadoLinea(anyLong(), anyLong(), any());
    }

    @Test
    void cambiarEstadoLineas_enBloque_pasaLasLineasYElEstado() throws Exception {
        when(comandaService.cambiarEstadoLineas(eq(1L), any())).thenReturn(comandaDto());

        mockMvc.perform(post("/api/comandas/1/lineas/estado").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineaIds\":[7,8],\"estado\":\"EN_PREPARACION\"}"))
                .andExpect(status().isOk());

        verify(comandaService).cambiarEstadoLineas(1L, new com.costasruben.ovellanegra.dto.CambiarEstadoLineasRequest(
                List.of(7L, 8L), EstadoLinea.EN_PREPARACION));
    }

    @Test
    void cambiarEstadoLineas_sinLineas_400() throws Exception {
        mockMvc.perform(post("/api/comandas/1/lineas/estado").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineaIds\":[],\"estado\":\"LISTA\"}"))
                .andExpect(status().isBadRequest());

        verify(comandaService, never()).cambiarEstadoLineas(anyLong(), any());
    }

    @Test
    void marchar_pasaElCurso() throws Exception {
        when(comandaService.marchar(1L, com.costasruben.ovellanegra.enums.Curso.SEGUNDO)).thenReturn(comandaDto());

        mockMvc.perform(post("/api/comandas/1/marchar").param("curso", "SEGUNDO"))
                .andExpect(status().isOk());

        verify(comandaService).marchar(1L, com.costasruben.ovellanegra.enums.Curso.SEGUNDO);
    }

    @Test
    void marchar_cursoInvalido_400() throws Exception {
        mockMvc.perform(post("/api/comandas/1/marchar").param("curso", "TERCERO"))
                .andExpect(status().isBadRequest());

        verify(comandaService, never()).marchar(anyLong(), any());
    }

    @Test
    void anularLinea_devuelveLaComandaO204SiSeQuedaVacia() throws Exception {
        when(comandaService.anularLinea(eq(1L), eq(7L), any())).thenReturn(java.util.Optional.of(comandaDto()));
        mockMvc.perform(post("/api/comandas/1/lineas/7/anular").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cantidad\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));

        when(comandaService.anularLinea(eq(1L), eq(8L), any())).thenReturn(java.util.Optional.empty());
        mockMvc.perform(post("/api/comandas/1/lineas/8/anular").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cantidad\":2,\"motivo\":\"Error\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void anularLinea_cantidadInvalida_400SinLlamarAlServicio() throws Exception {
        mockMvc.perform(post("/api/comandas/1/lineas/7/anular").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cantidad\":0}"))
                .andExpect(status().isBadRequest());
        verify(comandaService, never()).anularLinea(anyLong(), anyLong(), any());
    }
}
