package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ComandaDto;
import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.service.ComandaService;
import com.costasruben.ovellanegra.service.MesaService;
import com.costasruben.ovellanegra.service.PlatoService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** El slug lo resuelve TenantFilter (probado en TenantFilterTest); aquí solo el enrutado a los servicios. */
@WebMvcTest(PublicController.class)
@AutoConfigureMockMvc(addFilters = false)
class PublicControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private PlatoService platoService;
    @MockitoBean private MesaService mesaService;
    @MockitoBean private com.costasruben.ovellanegra.service.MenuService menuService;
    @MockitoBean private com.costasruben.ovellanegra.service.OpcionesService opcionesService;
    @MockitoBean private com.costasruben.ovellanegra.service.MarcaService marcaService;
    @MockitoBean private ComandaService comandaService;

    @Test
    void carta_devuelveLosPlatosDisponibles() throws Exception {
        PlatoDto p = new PlatoDto();
        p.setNombre("Croquetas");
        when(platoService.obtenerCarta()).thenReturn(List.of(p));

        mockMvc.perform(get("/api/public/ovella-negra/carta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Croquetas"));
    }

    @Test
    void crearComanda_valida_devuelve201() throws Exception {
        when(comandaService.crearComanda(any())).thenReturn(new ComandaDto());

        mockMvc.perform(post("/api/public/ovella-negra/comandas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mesaId\":1,\"lineas\":[{\"platoId\":3,\"cantidad\":1}]}"))
                .andExpect(status().isCreated());
    }

    @Test
    void crearComanda_sinMesa_devuelve400() throws Exception {
        mockMvc.perform(post("/api/public/ovella-negra/comandas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineas\":[{\"platoId\":3,\"cantidad\":1}]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(comandaService);
    }

    @Test
    void mesaPorNumero_inexistente_devuelve404() throws Exception {
        when(mesaService.obtenerPorNumero(99)).thenThrow(new EntityNotFoundException("Mesa no encontrada"));
        mockMvc.perform(get("/api/public/ovella-negra/mesas/numero/99")).andExpect(status().isNotFound());
    }
}
