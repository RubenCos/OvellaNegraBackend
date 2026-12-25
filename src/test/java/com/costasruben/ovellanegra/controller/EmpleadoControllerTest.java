package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.DispositivoDto;
import com.costasruben.ovellanegra.dto.EmpleadoDto;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoDispositivo;
import com.costasruben.ovellanegra.service.AccesoService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EmpleadoController.class)
@AutoConfigureMockMvc(addFilters = false)
class EmpleadoControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AccesoService accesoService;
    @MockitoBean private com.costasruben.ovellanegra.tenant.DispositivosCaidos caidos;

    private final EmpleadoDto ana = new EmpleadoDto(2L, "Ana", RolEmpleado.CAMARERO, "#7FD1AE", true);

    @Test
    void empleadosParaEntrar_noLlevanPin() throws Exception {
        when(accesoService.empleadosParaEntrar()).thenReturn(List.of(ana));
        mockMvc.perform(get("/api/dispositivo/empleados"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Ana"))
                .andExpect(jsonPath("$[0].pin").doesNotExist())
                .andExpect(jsonPath("$[0].pinHash").doesNotExist());
    }

    @Test
    void crear_conDatosValidos_devuelve201() throws Exception {
        when(accesoService.crearEmpleado(any())).thenReturn(ana);
        mockMvc.perform(post("/api/empleados").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"rol\":\"CAMARERO\",\"pin\":\"1234\",\"color\":\"#7FD1AE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2));
    }

    @Test
    void crear_conPinDeTresCifras_devuelve400() throws Exception {
        mockMvc.perform(post("/api/empleados").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"rol\":\"CAMARERO\",\"pin\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.pin").exists());
        verifyNoInteractions(accesoService);
    }

    @Test
    void crear_conRolInexistente_devuelve400() throws Exception {
        mockMvc.perform(post("/api/empleados").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"rol\":\"JEFE\",\"pin\":\"1234\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(accesoService);
    }

    @Test
    void cambiarPin_devuelve204() throws Exception {
        mockMvc.perform(patch("/api/empleados/2/pin").contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"4321\"}"))
                .andExpect(status().isNoContent());
        verify(accesoService).cambiarPin(eq(2L), any());
    }

    @Test
    void modificar_empleadoInexistente_devuelve404() throws Exception {
        when(accesoService.modificarEmpleado(eq(99L), any())).thenThrow(new EntityNotFoundException("Empleado no encontrado: 99"));
        mockMvc.perform(patch("/api/empleados/99").contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void darDeBajaDispositivo_devuelveElDispositivoInactivo() throws Exception {
        when(accesoService.activarDispositivo(4L, false))
                .thenReturn(new DispositivoDto(4L, "Barra", TipoDispositivo.TPV, "TPV1", false, LocalDateTime.now()));
        mockMvc.perform(patch("/api/dispositivos/4").param("activo", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(false));
    }
}
