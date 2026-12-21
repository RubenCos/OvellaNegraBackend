package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Cobro, devolución y cadena de registros con toda la aplicación contra la BD (MySQL local). */
@SpringBootTest(properties = {"verifactu.productor.nif=B12345674", "verifactu.productor.nombre=Productor de pruebas SL"})
@AutoConfigureMockMvc
class VerifactuIntegracionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;
    @Autowired private RestauranteRepository restauranteRepository;
    @Autowired private MesaRepository mesaRepository;
    @Autowired private PlatoRepository platoRepository;
    @Autowired private ComandaRepository comandaRepository;
    @Autowired private TicketRepository ticketRepository;
    @Autowired private PagoLineaRepository pagoLineaRepository;
    @Autowired private LineaDevueltaRepository lineaDevueltaRepository;
    @Autowired private RegistroFacturacionRepository registroRepository;
    @Autowired private EmpleadoRepository empleadoRepository;
    @Autowired private DispositivoRepository dispositivoRepository;
    @Autowired private ZonaRepository zonaRepository;
    @Autowired private SerieTicketRepository serieTicketRepository;
    @Autowired private OperacionIdempotenteRepository operacionRepository;

    private Restaurante r;
    private String admin, dispositivo, camarero, encargado;
    private Long raxo, auga;

    private <T> T enRestaurante(Supplier<T> accion) {
        TenantContext.set(r.getId());
        try {
            return tx.execute(st -> accion.get());
        } finally {
            TenantContext.clear();
        }
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String token, String cuerpo) {
        if (token != null) b.header("Authorization", "Bearer " + token);
        return cuerpo == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    private static String leer(MvcResult res, String ruta) throws Exception {
        Object v = JsonPath.read(res.getResponse().getContentAsString(), ruta);
        return v == null ? null : v.toString();
    }

    private String empleado(String nombre, String rol) throws Exception {
        MvcResult res = mockMvc.perform(json(post("/api/empleados"), admin,
                "{\"nombre\":\"" + nombre + "\",\"rol\":\"" + rol + "\",\"pin\":\"1234\"}")).andExpect(status().isCreated()).andReturn();
        MvcResult t = mockMvc.perform(json(post("/api/auth/empleado"), dispositivo,
                "{\"empleadoId\":" + leer(res, "$.id") + ",\"pin\":\"1234\"}")).andExpect(status().isOk()).andReturn();
        return leer(t, "$.token");
    }

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        Restaurante nuevo = new Restaurante("Test", "test-vf-" + sufijo, "VF" + sufijo, passwordEncoder.encode("9999"), false);
        nuevo.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        r = restauranteRepository.save(nuevo);
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        enRestaurante(() -> {
            mesaRepository.save(Mesa.builder().numero(1).capacidad(4).build());
            mesaRepository.save(Mesa.builder().numero(2).capacidad(4).build());
            return null;
        });
        raxo = enRestaurante(() -> platoRepository.save(Plato.builder().nombre("Raxo").precio(new BigDecimal("10.00"))
                .categoria(CategoriaPlato.SEGUNDO).build()).getId());
        auga = enRestaurante(() -> platoRepository.save(Plato.builder().nombre("Auga").precio(new BigDecimal("2.00"))
                .categoria(CategoriaPlato.BEBIDA).build()).getId());
        MvcResult reg = mockMvc.perform(json(post("/api/auth/dispositivo"), null,
                "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"9999\",\"nombre\":\"Barra\",\"tipo\":\"TPV\"}"))
                .andExpect(status().isCreated()).andReturn();
        dispositivo = leer(reg, "$.token");
        camarero = empleado("Ana", "CAMARERO");
        encargado = empleado("Xosé", "ENCARGADO");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            registroRepository.deleteAll();
            lineaDevueltaRepository.deleteAll();
            pagoLineaRepository.deleteAll();
            ticketRepository.deleteAll(ticketRepository.findAll().stream().filter(t -> t.getTicketRectificado() != null).toList());
            ticketRepository.deleteAll();
            comandaRepository.deleteAll();
            mesaRepository.deleteAll();
            platoRepository.deleteAll();
            empleadoRepository.deleteAll();
            dispositivoRepository.deleteAll();
            zonaRepository.deleteAll();
            serieTicketRepository.deleteAll();
            operacionRepository.deleteAll();
            return null;
        });
        restauranteRepository.delete(r);
    }

    /** Dos raxos y un agua (22 € + 10 % = 24,20 €) cobrados de una vez. Devuelve el id de la factura. */
    private String cobrarMesa(int numero) throws Exception {
        Long mesaId = enRestaurante(() -> mesaRepository.findByNumero(numero).orElseThrow().getId());
        mockMvc.perform(json(post("/api/comandas"), camarero, "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + raxo
                + ",\"cantidad\":2},{\"platoId\":" + auga + ",\"cantidad\":1}]}")).andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/cobro/ticket/" + numero), camarero, null)).andExpect(status().isOk());
        MvcResult pago = mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                        "{\"mesaNumero\":" + numero + ",\"metodoPago\":\"TARJETA\",\"importe\":24.20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true))
                .andExpect(jsonPath("$.fechaExpedicion").value(LocalDate.now(VerifactuService.ZONA).toString()))
                .andReturn();
        return leer(pago, "$.id");
    }

    private List<RegistroFacturacion> cadena() {
        return enRestaurante(() -> registroRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(RegistroFacturacion::getId)).toList());
    }

    /** Cada eslabón cuelga del anterior y su huella se recalcula igual desde lo guardado. */
    private static void assertCadenaIntegra(List<RegistroFacturacion> cadena) {
        String anterior = null;
        for (RegistroFacturacion g : cadena) {
            assertThat(g.getHuellaAnterior()).isEqualTo(anterior);
            assertThat(g.getHuella()).isEqualTo(VerifactuXml.sha256("IDEmisorFactura=" + g.getNifEmisor()
                    + "&NumSerieFactura=" + g.getNumSerieFactura()
                    + "&FechaExpedicionFactura=" + VerifactuXml.fecha(g.getFechaExpedicion())
                    + "&TipoFactura=" + g.getTipoFactura() + "&CuotaTotal=" + VerifactuXml.importe(g.getCuotaTotal())
                    + "&ImporteTotal=" + VerifactuXml.importe(g.getImporteTotal()) + "&Huella=" + (anterior == null ? "" : anterior)
                    + "&FechaHoraHusoGenRegistro=" + g.getFechaHoraHusoGenRegistro()));
            anterior = g.getHuella();
        }
    }

    @Test
    void cobro_devolucionParcial_yDelResto_conSusRectificativasYLaCaja() throws Exception {
        String factura = cobrarMesa(1);
        MvcResult detalle = mockMvc.perform(json(get("/api/cobro/tickets/" + factura), encargado, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1-000001"))
                .andExpect(jsonPath("$.lineas.length()").value(2))
                .andReturn();
        String lineaRaxo = leer(detalle, "$.lineas[?(@.platoNombre=='Raxo')].lineaId").replaceAll("[\\[\\]]", "");

        // El camarero no ve facturas ni devuelve.
        mockMvc.perform(json(get("/api/cobro/tickets"), camarero, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), camarero, "{\"metodoPago\":\"EFECTIVO\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                        "{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":" + lineaRaxo + ",\"cantidad\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1R-000001"))
                .andExpect(jsonPath("$.tipoFactura").value("R5"))
                .andExpect(jsonPath("$.rectifica").value("TPV1-000001"))
                .andExpect(jsonPath("$.totalConIva").value(-11.0))
                .andExpect(jsonPath("$.lineas[0].cantidad").value(1));

        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                        "{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":" + lineaRaxo + ",\"cantidad\":2}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("De «Raxo» solo quedan 1 por devolver."));

        MvcResult resto = mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                        "{\"metodoPago\":\"TARJETA\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1R-000002"))
                .andExpect(jsonPath("$.totalConIva").value(-13.2))
                .andReturn();

        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado, "{\"metodoPago\":\"TARJETA\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/cobro/tickets/" + leer(resto, "$.id") + "/devolucion"), encargado, "{\"metodoPago\":\"TARJETA\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(json(get("/api/cobro/tickets/" + factura), encargado, null))
                .andExpect(jsonPath("$.lineas[?(@.platoNombre=='Raxo')].devueltas").value(2))
                .andExpect(jsonPath("$.rectificativas.length()").value(2));
        mockMvc.perform(json(get("/api/cobro/tickets"), encargado, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));

        // La caja: +24,20 con tarjeta, −11 en efectivo y −13,20 con tarjeta.
        MvcResult caja = mockMvc.perform(json(get("/api/caja/hoy"), admin, null)).andExpect(status().isOk()).andReturn();
        assertThat(new BigDecimal(leer(caja, "$.totalGeneral"))).isEqualByComparingTo("0");
        assertThat(new BigDecimal(leer(caja, "$.totalEfectivo"))).isEqualByComparingTo("-11.00");

        List<RegistroFacturacion> cadena = cadena();
        assertThat(cadena).extracting(RegistroFacturacion::getTipoFactura).containsExactly("F2", "R5", "R5");
        assertThat(cadena).allMatch(g -> g.getEstado() == EstadoRegistro.PENDIENTE);
        assertThat(cadena.get(1).getXml()).contains("<sum1:TipoRectificativa>I</sum1:TipoRectificativa>")
                .contains("<sum1:IDFacturaRectificada><sum1:IDEmisorFactura>12345678Z</sum1:IDEmisorFactura>"
                        + "<sum1:NumSerieFactura>TPV1-000001</sum1:NumSerieFactura>");
        assertCadenaIntegra(cadena);
        EsquemaAeat.validarSobre(VerifactuXml.sobre("12345678Z", "Pepe Pérez",
                cadena.stream().map(RegistroFacturacion::getXml).toList()));
    }

    @Test
    void dosCobrosALaVez_formanUnaSolaCadena() throws Exception {
        String[] comandas = new String[2];
        for (int mesa = 1; mesa <= 2; mesa++) {
            int n = mesa;
            Long mesaId = enRestaurante(() -> mesaRepository.findByNumero(n).orElseThrow().getId());
            mockMvc.perform(json(post("/api/comandas"), camarero, "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + auga
                    + ",\"cantidad\":1}]}")).andExpect(status().isCreated());
            mockMvc.perform(json(post("/api/cobro/ticket/" + mesa), camarero, null)).andExpect(status().isOk());
        }
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Integer>> cobros = new java.util.ArrayList<>();
        for (int mesa = 1; mesa <= 2; mesa++) {
            int n = mesa;
            cobros.add(hilos.submit(() -> {
                salida.await();
                return mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                        "{\"mesaNumero\":" + n + ",\"metodoPago\":\"EFECTIVO\",\"importe\":2.20}")).andReturn().getResponse().getStatus();
            }));
        }
        salida.countDown();
        for (Future<Integer> c : cobros) assertThat(c.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        hilos.shutdown();

        List<RegistroFacturacion> cadena = cadena();
        assertThat(cadena).hasSize(2);
        assertCadenaIntegra(cadena);
    }

    @Test
    void sinNif_cobraIgualPeroNoHayRegistro() throws Exception {
        Restaurante sinNif = restauranteRepository.findById(r.getId()).orElseThrow();
        sinNif.cambiarDatosFiscales(null, null, null);
        restauranteRepository.save(sinNif);
        cobrarMesa(1);
        assertThat(cadena()).isEmpty();
    }
}
