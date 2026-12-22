package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.service.CambioMesaService;
import com.costasruben.ovellanegra.service.MesaService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MesaController.class)
@AutoConfigureMockMvc(addFilters = false)
class MesaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MesaService mesaService;

    @MockitoBean
    private CambioMesaService cambioMesaService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private MesaDto mesaDto() {
        MesaDto dto = new MesaDto();
        dto.setId(1L);
        dto.setNumero(5);
        dto.setCapacidad(4);
        dto.setEstado(EstadoMesa.LIBRE);
        return dto;
    }

    @Test
    void listar_devuelveTodasLasMesas() throws Exception {
        when(mesaService.listarTodas()).thenReturn(List.of(mesaDto()));

        mockMvc.perform(get("/api/mesas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].numero").value(5));
    }

    @Test
    void getById_devuelveMesaExistente() throws Exception {
        when(mesaService.obtenerPorId(1L)).thenReturn(mesaDto());

        mockMvc.perform(get("/api/mesas/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacidad").value(4));
    }

    @Test
    void getById_mesaInexistente_devuelve404() throws Exception {
        when(mesaService.obtenerPorId(99L)).thenThrow(new EntityNotFoundException("Mesa no encontrada: 99"));

        mockMvc.perform(get("/api/mesas/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getByNumero_devuelveMesaExistente() throws Exception {
        when(mesaService.obtenerPorNumero(5)).thenReturn(mesaDto());

        mockMvc.perform(get("/api/mesas/numero/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void crear_devuelve201ConMesaCreada() throws Exception {
        MesaDto request = mesaDto();
        request.setId(null);
        when(mesaService.crear(any())).thenReturn(mesaDto());

        mockMvc.perform(post("/api/mesas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void cambiarEstado_devuelveMesaActualizada() throws Exception {
        MesaDto ocupada = mesaDto();
        ocupada.setEstado(EstadoMesa.OCUPADA);
        when(mesaService.cambiarEstado(1L, EstadoMesa.OCUPADA)).thenReturn(ocupada);

        mockMvc.perform(patch("/api/mesas/1/estado").param("estado", "OCUPADA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("OCUPADA"));
    }

    @Test
    void actualizarPosicion_conDatosValidos_devuelveMesaActualizada() throws Exception {
        MesaDto movida = mesaDto();
        movida.setPosX(42.5);
        movida.setPosY(67.0);
        when(mesaService.actualizarPosicion(eq(1L), any())).thenReturn(movida);

        String body = objectMapper.writeValueAsString(Map.of("posX", 42.5, "posY", 67.0));

        mockMvc.perform(patch("/api/mesas/1/posicion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posX").value(42.5))
                .andExpect(jsonPath("$.posY").value(67.0));
    }

    @Test
    void actualizarPosicion_fueraDeRango_devuelve400ConDetalleDeCampos() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("posX", 150.0, "posY", 50.0));

        mockMvc.perform(patch("/api/mesas/1/posicion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.posX").exists());

        verify(mesaService, never()).actualizarPosicion(any(), any());
    }

    @Test
    void mover_devuelveLaMesaDeDestino_ySinDestinoEs400() throws Exception {
        when(cambioMesaService.mover(9L, new com.costasruben.ovellanegra.dto.MoverMesaRequest(1L, true))).thenReturn(mesaDto());

        mockMvc.perform(post("/api/mesas/9/mover").contentType(MediaType.APPLICATION_JSON).content("{\"destinoId\":1,\"juntar\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.numero").value(5));
        mockMvc.perform(post("/api/mesas/9/mover").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.campos.destinoId").exists());
    }

    @Test
    void actualizarPosicion_sinPosY_devuelve400ConDetalleDeCampos() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("posX", 42.5));

        mockMvc.perform(patch("/api/mesas/1/posicion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.posY").exists());

        verify(mesaService, never()).actualizarPosicion(any(), any());
    }
}
