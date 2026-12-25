package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.ReciboDto;
import com.costasruben.ovellanegra.dto.ReciboLineaDto;
import com.costasruben.ovellanegra.dto.TicketDto;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.service.CobroService;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CobroController.class)
@AutoConfigureMockMvc(addFilters = false)
class CobroControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private com.costasruben.ovellanegra.service.DevolucionService devolucionService;

    @MockitoBean
    private com.costasruben.ovellanegra.service.FacturaCompletaService facturaCompletaService;

    @MockitoBean
    private CobroService cobroService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private TicketDto ticketDto(Integer mesaNumero) {
        TicketDto dto = new TicketDto();
        dto.setId(1L);
        dto.setMesaId(10L);
        dto.setMesaNumero(mesaNumero);
        dto.setSubtotal(new BigDecimal("10.00"));
        dto.setIvaPorc(new BigDecimal("10.00"));
        dto.setTotalConIva(new BigDecimal("11.00"));
        dto.setPagadoHastaAhora(BigDecimal.ZERO);
        dto.setPendiente(new BigDecimal("11.00"));
        dto.setPagado(false);
        return dto;
    }

    @Test
    void generarTicket_devuelveTicketDeLaMesa() throws Exception {
        when(cobroService.generarTicketPorNumero(5)).thenReturn(ticketDto(5));

        mockMvc.perform(post("/api/cobro/ticket/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mesaNumero").value(5))
                .andExpect(jsonPath("$.totalConIva").value(11.00));

        verify(cobroService).generarTicketPorNumero(5);
    }

    @Test
    void getTicketActivo_devuelveTicketExistente() throws Exception {
        when(cobroService.obtenerTicketActivoPorNumero(5)).thenReturn(ticketDto(5));

        mockMvc.perform(get("/api/cobro/ticket/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendiente").value(11.00));
    }

    @Test
    void getTicketActivo_sinTicketPendiente_devuelve400() throws Exception {
        when(cobroService.obtenerTicketActivoPorNumero(7))
                .thenThrow(new RestauranteException("No hay ticket pendiente para la mesa: 7"));

        mockMvc.perform(get("/api/cobro/ticket/7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No hay ticket pendiente para la mesa: 7"));
    }

    @Test
    void getTicketActivo_mesaInexistente_devuelve404() throws Exception {
        when(cobroService.obtenerTicketActivoPorNumero(99))
                .thenThrow(new EntityNotFoundException("Mesa no encontrada: 99"));

        mockMvc.perform(get("/api/cobro/ticket/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Mesa no encontrada: 99"));
    }

    @Test
    void pagar_conDatosValidos_devuelveTicketActualizado() throws Exception {
        TicketDto respuesta = ticketDto(5);
        respuesta.setPagadoHastaAhora(new BigDecimal("11.00"));
        respuesta.setPendiente(BigDecimal.ZERO);
        respuesta.setPagado(true);
        when(cobroService.pagar(any())).thenReturn(respuesta);

        String body = objectMapper.writeValueAsString(
                Map.of("mesaNumero", 5, "metodoPago", "EFECTIVO", "importe", 11.00));

        mockMvc.perform(post("/api/cobro/pagar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true))
                .andExpect(jsonPath("$.pendiente").value(0));
    }

    @Test
    void pagar_conCamposFaltantes_devuelve400ConDetalleDeCampos() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("importe", -1));

        mockMvc.perform(post("/api/cobro/pagar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Datos inválidos"))
                .andExpect(jsonPath("$.campos.mesaNumero").exists())
                .andExpect(jsonPath("$.campos.metodoPago").exists())
                .andExpect(jsonPath("$.campos.importe").exists());

        verify(cobroService, never()).pagar(any());
    }

    @Test
    void pagar_sinTicketPendiente_devuelve400() throws Exception {
        when(cobroService.pagar(any()))
                .thenThrow(new RestauranteException("No hay ticket pendiente para la mesa: 9"));

        String body = objectMapper.writeValueAsString(
                Map.of("mesaNumero", 9, "metodoPago", "EFECTIVO", "importe", 5.0));

        mockMvc.perform(post("/api/cobro/pagar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("No hay ticket pendiente para la mesa: 9"));
    }

    @Test
    void pagar_conPagoParcial_aceptaImporteMenorQuePendiente() throws Exception {
        TicketDto respuesta = ticketDto(5);
        respuesta.setPagadoHastaAhora(new BigDecimal("4.00"));
        respuesta.setPendiente(new BigDecimal("7.00"));
        respuesta.setPagado(false);
        when(cobroService.pagar(any())).thenReturn(respuesta);

        String body = objectMapper.writeValueAsString(
                Map.of("mesaNumero", 5, "metodoPago", "TARJETA", "importe", 4.00));

        mockMvc.perform(post("/api/cobro/pagar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(false))
                .andExpect(jsonPath("$.pendiente").value(7.00));

        verify(cobroService).pagar(argThat(req ->
                req.getMesaNumero().equals(5)
                        && req.getMetodoPago().equals("TARJETA")
                        && req.getImporte().compareTo(new BigDecimal("4.00")) == 0));
    }

    @Test
    void pagar_devuelveUltimoReciboEnLaRespuesta() throws Exception {
        TicketDto respuesta = ticketDto(5);
        respuesta.setUltimoRecibo(reciboDto());
        when(cobroService.pagar(any())).thenReturn(respuesta);

        String body = objectMapper.writeValueAsString(
                Map.of("mesaNumero", 5, "metodoPago", "EFECTIVO", "importe", 13.20));

        mockMvc.perform(post("/api/cobro/pagar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ultimoRecibo.numero").value(42))
                .andExpect(jsonPath("$.ultimoRecibo.mesaNumero").value(5))
                .andExpect(jsonPath("$.ultimoRecibo.lineas[0].platoNombre").value("Tortilla de Patata"));
    }

    @Test
    void getRecibo_devuelveReciboDelPago() throws Exception {
        when(cobroService.obtenerRecibo(42L)).thenReturn(reciboDto());

        mockMvc.perform(get("/api/cobro/recibos/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numero").value(42))
                .andExpect(jsonPath("$.importe").value(13.20))
                .andExpect(jsonPath("$.lineas[0].cantidad").value(1));
    }

    @Test
    void getRecibo_pagoInexistente_devuelve404() throws Exception {
        when(cobroService.obtenerRecibo(99L))
                .thenThrow(new EntityNotFoundException("Pago no encontrado: 99"));

        mockMvc.perform(get("/api/cobro/recibos/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Pago no encontrado: 99"));
    }

    private ReciboDto reciboDto() {
        ReciboDto dto = new ReciboDto();
        dto.setNumero(42L);
        dto.setFecha(LocalDateTime.now());
        dto.setMesaNumero(5);
        dto.setMetodoPago("EFECTIVO");
        dto.setImporte(new BigDecimal("13.20"));
        ReciboLineaDto linea = new ReciboLineaDto();
        linea.setPlatoNombre("Tortilla de Patata");
        linea.setCantidad(1);
        linea.setPrecioUnitario(new BigDecimal("4.50"));
        linea.setSubtotal(new BigDecimal("4.50"));
        dto.setLineas(List.of(linea));
        return dto;
    }

    @Test
    void devolucion_conMetodoValido_devuelve201ConLaRectificativa() throws Exception {
        when(devolucionService.devolver(eq(5L), any())).thenReturn(new com.costasruben.ovellanegra.dto.FacturaDto(9L,
                "TPV1R-000001", "R5", java.time.LocalDate.of(2026, 12, 21), null, 1, new BigDecimal("-10.00"),
                new BigDecimal("10.00"), new BigDecimal("-11.00"), "EFECTIVO", "TPV1-000004", null, null, null, null,
                null, null, null, List.of(), List.of()));
        mockMvc.perform(post("/api/cobro/tickets/5/devolucion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":3,\"cantidad\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1R-000001"));
    }

    private static final String CLIENTE = "{\"cliente\":{\"tipoId\":\"NIF\",\"identificacion\":\"B12345674\",\"nombre\":\"Cliente SL\",\"domicilio\":\"Rúa 1\"}}";

    @Test
    void facturaCompleta_yCorregirCliente_piden_todosLosDatos() throws Exception {
        for (String accion : List.of("completa", "cliente")) {
            mockMvc.perform(post("/api/cobro/tickets/5/" + accion).contentType(MediaType.APPLICATION_JSON).content(CLIENTE))
                    .andExpect(status().isCreated());
            for (String mal : List.of("{}", CLIENTE.replace("Rúa 1", " "), CLIENTE.replace("\"NIF\"", "\"DNI\"")))
                mockMvc.perform(post("/api/cobro/tickets/5/" + accion).contentType(MediaType.APPLICATION_JSON).content(mal))
                        .andExpect(status().isBadRequest());
        }
        verify(facturaCompletaService, times(1)).emitir(eq(5L), any());
        verify(facturaCompletaService, times(1)).corregirCliente(eq(5L), any());
    }

    @Test
    void anular_sinMotivo_devuelve400() throws Exception {
        mockMvc.perform(post("/api/cobro/tickets/5/anular").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\":\"Prueba\",\"metodoPago\":\"EFECTIVO\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/cobro/tickets/5/anular").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\":\" \",\"metodoPago\":\"EFECTIVO\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void devolucion_conMetodoOCantidadInvalidos_devuelve400() throws Exception {
        mockMvc.perform(post("/api/cobro/tickets/5/devolucion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"metodoPago\":\"VALES\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/cobro/tickets/5/devolucion").contentType(MediaType.APPLICATION_JSON)
                .content("{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":3,\"cantidad\":0}]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(devolucionService);
    }

    @Test
    void descuento_conPorcentajeFueraDeRango_devuelve400() throws Exception {
        for (String cuerpo : List.of("{}", "{\"porcentaje\":-1}", "{\"porcentaje\":100.5}", "{\"porcentaje\":10,\"cantidad\":0}"))
            mockMvc.perform(post("/api/cobro/mesas/3/descuento").contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        verifyNoInteractions(cobroService);
    }
}
