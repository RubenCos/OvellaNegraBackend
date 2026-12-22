package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.dto.MesaAbiertaDto;
import com.costasruben.ovellanegra.dto.MovimientoCajaDto;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.TipoMovimiento;
import com.costasruben.ovellanegra.exception.MesasAbiertasException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.costasruben.ovellanegra.dto.InformeCajaDto;
import com.costasruben.ovellanegra.dto.PagoLogDto;
import com.costasruben.ovellanegra.service.CajaService;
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

@WebMvcTest(CajaController.class)
@AutoConfigureMockMvc(addFilters = false)
class CajaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private com.costasruben.ovellanegra.service.AccesoService accesoService;

    @MockitoBean
    private CajaService cajaService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private InformeCajaDto informeDto() {
        InformeCajaDto dto = new InformeCajaDto();
        dto.setDesde(LocalDateTime.now().minusHours(3));
        dto.setHasta(LocalDateTime.now());
        PagoLogDto pago = new PagoLogDto();
        pago.setId(1L);
        pago.setFecha(LocalDateTime.now());
        pago.setMesaNumero(5);
        pago.setTicketId(10L);
        pago.setMetodoPago("EFECTIVO");
        pago.setImporte(new BigDecimal("8.80"));
        dto.setPagos(List.of(pago));
        dto.setTotalEfectivo(new BigDecimal("8.80"));
        dto.setTotalTarjeta(BigDecimal.ZERO);
        dto.setTotalBizum(BigDecimal.ZERO);
        dto.setTotalOtros(BigDecimal.ZERO);
        dto.setTotalGeneral(new BigDecimal("8.80"));
        dto.setNumPagos(1);
        return dto;
    }

    private CierreCajaDto cierreDto() {
        CierreCajaDto dto = new CierreCajaDto();
        dto.setId(1L);
        dto.setFechaInicio(LocalDateTime.now().minusHours(3));
        dto.setFechaFin(LocalDateTime.now());
        dto.setTotalEfectivo(new BigDecimal("8.80"));
        dto.setTotalTarjeta(BigDecimal.ZERO);
        dto.setTotalBizum(BigDecimal.ZERO);
        dto.setTotalOtros(BigDecimal.ZERO);
        dto.setTotalGeneral(new BigDecimal("8.80"));
        dto.setNumPagos(1);
        dto.setFondoCaja(new BigDecimal("50.00"));
        dto.setEfectivoContado(new BigDecimal("150.00"));
        dto.setDescuadre(new BigDecimal("91.20"));
        dto.setResponsable("Ana");
        return dto;
    }

    @Test
    void getInformeHoy_devuelveTotalesYPagos() throws Exception {
        when(cajaService.obtenerInformeHoy()).thenReturn(informeDto());

        mockMvc.perform(get("/api/caja/hoy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalGeneral").value(8.80))
                .andExpect(jsonPath("$.numPagos").value(1))
                .andExpect(jsonPath("$.pagos[0].metodoPago").value("EFECTIVO"))
                .andExpect(jsonPath("$.pagos[0].mesaNumero").value(5));
    }

    @Test
    void cerrarCaja_conDatosValidos_devuelve201ConDescuadre() throws Exception {
        when(cajaService.cerrarCaja(any())).thenReturn(cierreDto());

        String body = objectMapper.writeValueAsString(
                Map.of("efectivoContado", 150.00, "fondoCaja", 50.00, "responsable", "Ana"));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.descuadre").value(91.20))
                .andExpect(jsonPath("$.fondoCaja").value(50.00))
                .andExpect(jsonPath("$.responsable").value("Ana"));
    }

    @Test
    void cerrarCaja_sinEfectivoContadoNiRecuento_devuelveElErrorDelServicio() throws Exception {
        when(cajaService.cerrarCaja(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Indica el efectivo contado o el recuento por billetes y monedas"));
        String body = objectMapper.writeValueAsString(Map.of("fondoCaja", 50.00, "responsable", "Ana"));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Indica el efectivo contado o el recuento por billetes y monedas"));
    }

    @Test
    void cerrarCaja_conMesasAbiertas_devuelve409ConLaLista() throws Exception {
        when(cajaService.cerrarCaja(any())).thenThrow(new MesasAbiertasException(
                List.of(new MesaAbiertaDto(7, "Terraza", EstadoMesa.ESPERANDO_COBRO))));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"efectivoContado\":10,\"fondoCaja\":10}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Queda 1 mesa abierta."))
                .andExpect(jsonPath("$.mesasAbiertas[0].numero").value(7))
                .andExpect(jsonPath("$.mesasAbiertas[0].zona").value("Terraza"));
    }

    @Test
    void cerrarCaja_pasaRecuentoYForzarAlServicio() throws Exception {
        when(cajaService.cerrarCaja(any())).thenReturn(cierreDto());

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fondoCaja\":50,\"recuento\":{\"50\":2,\"0.50\":4},\"forzar\":true}"))
                .andExpect(status().isCreated());

        verify(cajaService).cerrarCaja(argThat(r -> r.isForzar()
                && r.getRecuento().get("50") == 2 && r.getRecuento().get("0.50") == 4));
    }

    @Test
    void cerrarCaja_conUnidadesNegativasEnElRecuento_devuelve400() throws Exception {
        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fondoCaja\":50,\"recuento\":{\"50\":-1}}"))
                .andExpect(status().isBadRequest());
        verify(cajaService, never()).cerrarCaja(any());
    }

    @Test
    void registrarMovimiento_valido_devuelve201() throws Exception {
        when(cajaService.registrarMovimiento(any())).thenReturn(new MovimientoCajaDto(1L, LocalDateTime.now(),
                TipoMovimiento.SALIDA, new BigDecimal("20.00"), "Proveedor pan", "Ana"));

        mockMvc.perform(post("/api/caja/movimientos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"SALIDA\",\"importe\":20,\"concepto\":\"Proveedor pan\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.concepto").value("Proveedor pan"))
                .andExpect(jsonPath("$.empleado").value("Ana"));
    }

    @Test
    void registrarMovimiento_conImporteCero_devuelve400() throws Exception {
        mockMvc.perform(post("/api/caja/movimientos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"SALIDA\",\"importe\":0,\"concepto\":\"Proveedor\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.importe").value("El importe tiene que ser mayor que 0"));
        verify(cajaService, never()).registrarMovimiento(any());
    }

    @Test
    void registrarMovimiento_sinConcepto_devuelve400() throws Exception {
        mockMvc.perform(post("/api/caja/movimientos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"ENTRADA\",\"importe\":5,\"concepto\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.concepto").value("Indica el concepto"));
        verify(cajaService, never()).registrarMovimiento(any());
    }

    @Test
    void registrarMovimiento_sinTipo_devuelve400() throws Exception {
        mockMvc.perform(post("/api/caja/movimientos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"importe\":5,\"concepto\":\"Cambio\"}"))
                .andExpect(status().isBadRequest());
        verify(cajaService, never()).registrarMovimiento(any());
    }

    @Test
    void getCierre_devuelveElZConSuNumero() throws Exception {
        CierreCajaDto z = cierreDto();
        z.setNumero(12L);
        when(cajaService.obtenerCierre(1L)).thenReturn(z);
        mockMvc.perform(get("/api/caja/cierres/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numero").value(12));
    }

    @Test
    void getCierre_inexistente_devuelve404() throws Exception {
        when(cajaService.obtenerCierre(99L)).thenThrow(new jakarta.persistence.EntityNotFoundException("Cierre no encontrado"));
        mockMvc.perform(get("/api/caja/cierres/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Cierre no encontrado"));
    }

    @Test
    void cerrarCaja_conEfectivoContadoNegativo_devuelve400() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("efectivoContado", -5.00, "fondoCaja", 50.00));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.efectivoContado").exists());

        verify(cajaService, never()).cerrarCaja(any());
    }

    @Test
    void cerrarCaja_sinFondoCaja_devuelve400ConDetalleDeCampos() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("efectivoContado", 150.00));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.fondoCaja").exists());

        verify(cajaService, never()).cerrarCaja(any());
    }

    @Test
    void cerrarCaja_conFondoCajaNegativo_devuelve400() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("efectivoContado", 150.00, "fondoCaja", -5.00));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.fondoCaja").exists());

        verify(cajaService, never()).cerrarCaja(any());
    }

    @Test
    void cerrarCaja_llamaAlServicioConLosDatosDelRequest() throws Exception {
        when(cajaService.cerrarCaja(any())).thenReturn(cierreDto());

        String body = objectMapper.writeValueAsString(
                Map.of("efectivoContado", 150.00, "fondoCaja", 50.00, "responsable", "Ana", "notas", "Turno de tarde"));

        mockMvc.perform(post("/api/caja/cierre")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        verify(cajaService).cerrarCaja(argThat(req ->
                req.getEfectivoContado().compareTo(new BigDecimal("150.00")) == 0
                        && req.getFondoCaja().compareTo(new BigDecimal("50.00")) == 0
                        && "Ana".equals(req.getResponsable())
                        && "Turno de tarde".equals(req.getNotas())));
    }

    @Test
    void getCierres_devuelveHistorico() throws Exception {
        when(cajaService.listarCierres()).thenReturn(List.of(cierreDto()));

        mockMvc.perform(get("/api/caja/cierres"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].descuadre").value(91.20));
    }
}
