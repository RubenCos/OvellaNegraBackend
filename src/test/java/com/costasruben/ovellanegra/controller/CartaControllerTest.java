package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.service.PlatoService;
import jakarta.persistence.EntityNotFoundException;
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
import java.util.Set;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CartaController.class)
@AutoConfigureMockMvc(addFilters = false)
class CartaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlatoService platoService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private PlatoDto platoDto() {
        PlatoDto dto = new PlatoDto();
        dto.setId(1L);
        dto.setNombre("Tortilla de patatas");
        dto.setDescripcion("Con cebolla");
        dto.setPrecio(new BigDecimal("8.50"));
        dto.setCategoria(CategoriaPlato.ENTRANTE);
        dto.setDisponible(true);
        dto.setResponsable(Responsable.COCINA);
        dto.setAlergenos(Set.of(Alergeno.GLUTEN, Alergeno.LACTEOS));
        return dto;
    }

    @Test
    void getCarta_devuelveTodosLosPlatos() throws Exception {
        when(platoService.obtenerCarta()).thenReturn(List.of(platoDto()));

        mockMvc.perform(get("/api/carta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Tortilla de patatas"))
                .andExpect(jsonPath("$[0].alergenos", hasSize(2)));
    }

    @Test
    void getTodas_devuelvePlatosDisponiblesYNoDisponibles() throws Exception {
        PlatoDto noDisponible = platoDto();
        noDisponible.setId(2L);
        noDisponible.setDisponible(false);
        when(platoService.obtenerTodos()).thenReturn(List.of(platoDto(), noDisponible));

        mockMvc.perform(get("/api/carta/admin/todas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].disponible").value(false));
    }

    @Test
    void getPorCategoria_filtraPorCategoria() throws Exception {
        when(platoService.obtenerPorCategoria(CategoriaPlato.BEBIDA)).thenReturn(List.of());

        mockMvc.perform(get("/api/carta/categoria/BEBIDA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        verify(platoService).obtenerPorCategoria(CategoriaPlato.BEBIDA);
    }

    @Test
    void getById_devuelvePlatoExistente() throws Exception {
        when(platoService.obtenerPorId(1L)).thenReturn(platoDto());

        mockMvc.perform(get("/api/carta/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precio").value(8.50));
    }

    @Test
    void getById_platoInexistente_devuelve404() throws Exception {
        when(platoService.obtenerPorId(99L)).thenThrow(new EntityNotFoundException("Plato no encontrado: 99"));

        mockMvc.perform(get("/api/carta/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Plato no encontrado: 99"));
    }

    @Test
    void crear_devuelve201ConPlatoCreado() throws Exception {
        PlatoDto request = platoDto();
        request.setId(null);
        PlatoDto creado = platoDto();
        when(platoService.crear(any())).thenReturn(creado);

        mockMvc.perform(post("/api/carta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void crear_conAlergenos_devuelvePlatoConAlergenos() throws Exception {
        PlatoDto request = platoDto();
        request.setId(null);
        PlatoDto creado = platoDto();
        when(platoService.crear(any())).thenReturn(creado);

        mockMvc.perform(post("/api/carta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alergenos", hasSize(2)));
    }

    @Test
    void crear_sinAlergenos_devuelvePlatoConListaVacia() throws Exception {
        PlatoDto request = platoDto();
        request.setId(null);
        request.setAlergenos(null);
        PlatoDto creado = platoDto();
        creado.setAlergenos(Set.of());
        when(platoService.crear(any())).thenReturn(creado);

        mockMvc.perform(post("/api/carta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alergenos", hasSize(0)));
    }

    @Test
    void actualizar_devuelvePlatoActualizado() throws Exception {
        PlatoDto actualizado = platoDto();
        actualizado.setPrecio(new BigDecimal("9.00"));
        when(platoService.actualizar(eq(1L), any())).thenReturn(actualizado);

        mockMvc.perform(put("/api/carta/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(actualizado)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precio").value(9.00));
    }

    @Test
    void disponibilidad_devuelve204() throws Exception {
        mockMvc.perform(patch("/api/carta/1/disponibilidad").param("disponible", "false"))
                .andExpect(status().isNoContent());

        verify(platoService).cambiarDisponibilidad(1L, false);
    }

    @Test
    void eliminar_devuelve204() throws Exception {
        mockMvc.perform(delete("/api/carta/1"))
                .andExpect(status().isNoContent());

        verify(platoService).eliminar(1L);
    }

    @Test
    void raciones_devuelve204YActualizaElServicio() throws Exception {
        mockMvc.perform(patch("/api/carta/1/raciones").param("cantidad", "15.0"))
                .andExpect(status().isNoContent());

        verify(platoService).actualizarRaciones(1L, new BigDecimal("15.0"));
    }

    @Test
    void raciones_sinCantidad_pasaNullParaBorrarElLimite() throws Exception {
        mockMvc.perform(patch("/api/carta/1/raciones"))
                .andExpect(status().isNoContent());

        verify(platoService).actualizarRaciones(1L, null);
    }
}
