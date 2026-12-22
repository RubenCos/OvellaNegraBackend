package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.tenant.TenantRunner;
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
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    @Autowired private TenantRunner tenantRunner;
    @Autowired private VerifactuService verifactuService;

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
        raxo = enRestaurante(() -> platoRepository.save(Plato.builder().nombre("Raxo").precio(new BigDecimal("11.00"))
                .categoria(CategoriaPlato.SEGUNDO).build()).getId());
        auga = enRestaurante(() -> platoRepository.save(Plato.builder().nombre("Auga").precio(new BigDecimal("2.20"))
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
            ticketRepository.deleteAll(ticketRepository.findAll().stream().filter(t -> t.getTicketOrigen() != null).toList());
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

    private static final String CLIENTE = cliente("NIF", "b-12345674", null);

    private static String cliente(String tipoId, String identificacion, String pais) {
        return "{\"tipoId\":\"" + tipoId + "\",\"identificacion\":\"" + identificacion + "\","
                + (pais == null ? "" : "\"pais\":\"" + pais + "\",")
                + "\"nombre\":\"Cliente SL\",\"domicilio\":\"Rúa do Cliente 5\"}";
    }

    private static String conCliente(String cliente) {
        return "{\"cliente\":" + cliente + "}";
    }

    private void pedir(int numero, int raxos) throws Exception {
        Long mesaId = enRestaurante(() -> mesaRepository.findByNumero(numero).orElseThrow().getId());
        mockMvc.perform(json(post("/api/comandas"), camarero, "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + raxo
                + ",\"cantidad\":" + raxos + "}]}")).andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/cobro/ticket/" + numero), camarero, null)).andExpect(status().isOk());
    }

    /** Dos raxos y un agua (24,20 €, IVA incluido) cobrados de una vez. Devuelve el id de la factura. */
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
            if (g.getOperacion() == OperacionRegistro.ANULACION) {
                assertThat(g.getHuella()).isEqualTo(VerifactuXml.sha256("IDEmisorFacturaAnulada=" + g.getNifEmisor()
                        + "&NumSerieFacturaAnulada=" + g.getNumSerieFactura()
                        + "&FechaExpedicionFacturaAnulada=" + VerifactuXml.fecha(g.getFechaExpedicion()) + "&Huella=" + anterior
                        + "&FechaHoraHusoGenRegistro=" + g.getFechaHoraHusoGenRegistro()));
                anterior = g.getHuella();
                continue;
            }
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

    private String linea(MvcResult ticket, String plato) throws Exception {
        return leer(ticket, "$.lineas[?(@.platoNombre=='" + plato + "' && @.descuentoPorc==null)].id").replaceAll("[\\[\\]]", "");
    }

    private MvcResult descontar(int mesa, String cuerpo) throws Exception {
        return mockMvc.perform(json(post("/api/cobro/mesas/" + mesa + "/descuento"), encargado, cuerpo)).andReturn();
    }

    private static void assertImporte(MvcResult res, String ruta, String esperado) throws Exception {
        assertThat(res.getResponse().getStatus()).as(res.getResponse().getContentAsString()).isEqualTo(200);
        assertThat(new BigDecimal(leer(res, ruta))).isEqualByComparingTo(esperado);
    }

    @Test
    void elPrecioLlevaElIvaDentro_yLaBaseSaleDelTotal() throws Exception {
        pedir(1, 3);
        MvcResult pago = mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                "{\"mesaNumero\":1,\"metodoPago\":\"BIZUM\",\"importe\":33.00}")).andReturn();
        assertImporte(pago, "$.totalConIva", "33.00");
        assertImporte(pago, "$.subtotal", "30.00");
        assertThat(cadena().getFirst().getCuotaTotal()).isEqualByComparingTo("3.00");
        MvcResult caja = mockMvc.perform(json(get("/api/caja/hoy"), admin, null)).andReturn();
        assertImporte(caja, "$.totalBizum", "33.00");
        assertImporte(caja, "$.ivas[0].base", "30.00");
    }

    @Test
    void descuentos_deUnasUnidades_yDeLaMesa_seCobranFacturanYSumanEnLaCaja() throws Exception {
        pedir(1, 3);
        MvcResult ticket = mockMvc.perform(json(get("/api/cobro/ticket/1"), camarero, null)).andReturn();
        String raxos = linea(ticket, "Raxo");
        mockMvc.perform(json(post("/api/cobro/mesas/1/descuento"), camarero, "{\"porcentaje\":100}")).andExpect(status().isForbidden());
        assertThat(descontar(1, "{\"porcentaje\":101}").getResponse().getStatus()).isEqualTo(400);
        assertThat(descontar(1, "{\"porcentaje\":10,\"cantidad\":1}").getResponse().getStatus()).isEqualTo(400);
        assertThat(descontar(1, "{\"porcentaje\":10,\"lineaId\":999999999}").getResponse().getStatus()).isEqualTo(404);
        assertThat(descontar(1, "{\"porcentaje\":10,\"lineaId\":" + raxos + ",\"cantidad\":4}").getResponse().getStatus()).isEqualTo(400);
        assertThat(descontar(2, "{\"porcentaje\":10}").getResponse().getStatus()).isEqualTo(400);

        // Uno invitado, y un 10 % en el resto: el invitado sigue invitado.
        MvcResult uno = descontar(1, "{\"porcentaje\":100,\"lineaId\":" + raxos + ",\"cantidad\":1,\"motivo\":\" Tardó mucho \"}");
        assertImporte(uno, "$.totalConIva", "22.00");
        assertThat(leer(uno, "$.lineas[?(@.descuentoPorc)].motivoDescuento")).contains("Tardó mucho");
        MvcResult mesa = descontar(1, "{\"porcentaje\":10}");
        assertImporte(mesa, "$.totalConIva", "19.80");
        assertThat(leer(mesa, "$.lineas.length()")).isEqualTo("2");
        assertImporte(mockMvc.perform(json(get("/api/caja/hoy"), encargado, null)).andReturn(), "$.descuentos", "13.20");

        String factura = leer(mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":19.80}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true)).andReturn(), "$.id");
        MvcResult detalle = mockMvc.perform(json(get("/api/cobro/tickets/" + factura), encargado, null))
                .andExpect(jsonPath("$.lineas.length()").value(2)).andReturn();
        String invitada = leer(detalle, "$.lineas[?(@.descuentoPorc==100)].lineaId").replaceAll("[\\[\\]]", "");
        String rebajada = leer(detalle, "$.lineas[?(@.descuentoPorc==10)].lineaId").replaceAll("[\\[\\]]", "");
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                "{\"metodoPago\":\"TARJETA\",\"lineas\":[{\"lineaId\":" + invitada + ",\"cantidad\":1}]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Eso estaba invitado: no hay dinero que devolver."));
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                "{\"metodoPago\":\"TARJETA\",\"motivo\":\"Estaba frío\",\"lineas\":[{\"lineaId\":" + rebajada + ",\"cantidad\":1}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.totalConIva").value(-9.9))
                .andExpect(jsonPath("$.motivoDevolucion").value("Estaba frío"));
        assertCadenaIntegra(cadena());
    }

    @Test
    void quitarElDescuento_vuelveAlPrecioDeCarta_yLoPagadoNoSeToca() throws Exception {
        pedir(1, 2);
        String raxos = linea(mockMvc.perform(json(get("/api/cobro/ticket/1"), camarero, null)).andReturn(), "Raxo");
        assertImporte(descontar(1, "{\"porcentaje\":33.33}"), "$.totalConIva", "14.66");
        assertImporte(descontar(1, "{\"porcentaje\":0}"), "$.totalConIva", "22.00");

        // Uno pagado a 11 €: el descuento solo alcanza al otro.
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero, "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":11,\"lineas\":[{\"lineaId\":"
                + raxos + ",\"cantidad\":1}]}")).andExpect(status().isOk());
        MvcResult mitad = descontar(1, "{\"porcentaje\":50}");
        assertImporte(mitad, "$.totalConIva", "16.50");
        assertImporte(mitad, "$.pendiente", "5.50");
        assertThat(descontar(1, "{\"porcentaje\":100,\"lineaId\":" + raxos + "}").getResponse().getStatus()).isEqualTo(400);

        mockMvc.perform(json(post("/api/cobro/mesas/1/cerrar"), encargado, "{}")).andExpect(status().isBadRequest());
        descontar(1, "{\"porcentaje\":100}");
        // Lo que queda está invitado: la mesa se cierra y la factura es por lo cobrado.
        MvcResult cierre = mockMvc.perform(json(post("/api/cobro/mesas/1/cerrar"), encargado, "{\"numeroTicket\":5}")).andReturn();
        assertImporte(cierre, "$.totalConIva", "11.00");
        assertThat(leer(cierre, "$.numeroCompleto")).isEqualTo("TPV1-000005");
        assertThat(totalCaja()).isEqualByComparingTo("11.00");
        assertThat(cadena()).singleElement().satisfies(g -> assertThat(g.getImporteTotal()).isEqualByComparingTo("11.00"));
    }

    @Test
    void mesaInvitadaEntera_seCierraSinFactura() throws Exception {
        pedir(1, 2);
        assertImporte(descontar(1, "{\"porcentaje\":100,\"motivo\":\"Cumpleaños\"}"), "$.totalConIva", "0");
        mockMvc.perform(json(post("/api/cobro/mesas/1/cerrar"), camarero, "{}")).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/cobro/mesas/1/cerrar"), encargado, "{\"numeroTicket\":1}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true)).andExpect(jsonPath("$.numeroCompleto").doesNotExist());
        assertThat(cadena()).isEmpty();
        assertThat(totalCaja()).isEqualByComparingTo("0");
        assertThat(enRestaurante(() -> mesaRepository.findByNumero(1).orElseThrow().getEstado()))
                .isEqualTo(com.costasruben.ovellanegra.enums.EstadoMesa.LIBRE);
        // El número no se gastó: la siguiente venta es la primera de la serie.
        cobrarMesa(1);
        assertThat(cadena().getFirst().getNumSerieFactura()).isEqualTo("TPV1-000001");

        mockMvc.perform(json(get("/api/caja/responsables"), encargado, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("Xosé")).andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(json(get("/api/caja/responsables"), camarero, null)).andExpect(status().isForbidden());
    }

    private String csv() throws Exception {
        String hoy = LocalDate.now(VerifactuService.ZONA).toString();
        return mockMvc.perform(json(get("/api/informes/facturas.csv?desde=" + hoy + "&hasta=" + hoy), admin, null)).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"facturas-" + hoy + "-a-" + hoy + ".csv\""))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Lo que sumaría la gestoría: la columna del total de las filas que cuentan. Un «;» entre comillas no separa. */
    private static BigDecimal sumaCsv(String csv) {
        return csv.lines().skip(1).map(l -> l.split(";(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1)).filter(c -> c[11].equals("Sí"))
                .map(c -> new BigDecimal(c[8].replace(',', '.'))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void assertVentasHoy(String total, int ventas) throws Exception {
        String hoy = LocalDate.now(VerifactuService.ZONA).toString();
        MvcResult informe = mockMvc.perform(json(get("/api/informes/ventas?desde=" + hoy + "&hasta=" + hoy), admin, null))
                .andExpect(jsonPath("$.ventas").value(ventas)).andReturn();
        assertImporte(informe, "$.total", total);
        assertThat(sumaCsv(csv())).isEqualByComparingTo(total);
        assertImporte(mockMvc.perform(json(get("/api/informes/resumen"), admin, null)).andReturn(), "$.hoy.total", total);
    }

    @Test
    void informes_cadaVentaCuentaUnaVez_conCanjesCorreccionesDevolucionesYAnulaciones() throws Exception {
        String una = cobrarMesa(1);
        assertVentasHoy("24.20", 1);
        // Canjeada por una completa: es la misma venta.
        String f3 = leer(mockMvc.perform(json(post("/api/cobro/tickets/" + una + "/completa"), camarero,
                conCliente(cliente("NIF", "b-12345674", null).replace("Cliente SL", "=1+1;SL")))).andReturn(), "$.id");
        assertVentasHoy("24.20", 1);
        assertThat(csv()).startsWith("\uFEFFNúmero;Fecha;").contains("Canjeada por TPV1F-000001;Sí").contains("Sustituye a TPV1-000001;No")
                .contains(";22,00;10,00;2,20;24,20;TARJETA;").contains("\"'=1+1;SL\""); // el nombre no se ejecuta como fórmula

        // Una completa al cobrar, corregida: la primera queda anulada y cuenta la nueva.
        pedir(2, 1);
        String f1 = leer(mockMvc.perform(json(post("/api/cobro/pagar"), camarero, "{\"mesaNumero\":2,\"metodoPago\":\"TARJETA\",\"importe\":11,\"cliente\":" + CLIENTE + "}")).andReturn(), "$.id");
        mockMvc.perform(json(post("/api/cobro/tickets/" + f1 + "/cliente"), encargado, conCliente(cliente("NIF", "12345678Z", null)))).andExpect(status().isCreated());
        assertVentasHoy("35.20", 2);
        // Una devolución resta y no es una venta; una anulada no cuenta.
        String linea = leer(mockMvc.perform(json(get("/api/cobro/tickets/" + f3), encargado, null)).andReturn(), "$.lineas[?(@.platoNombre=='Raxo')].lineaId").replaceAll("[\\[\\]]", "");
        mockMvc.perform(json(post("/api/cobro/tickets/" + f3 + "/devolucion"), encargado,
                "{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":" + linea + ",\"cantidad\":1}]}")).andExpect(status().isCreated());
        assertVentasHoy("24.20", 2);
        String prueba = cobrarMesa(1);
        mockMvc.perform(json(post("/api/cobro/tickets/" + prueba + "/anular"), encargado, "{\"motivo\":\"Prueba\",\"metodoPago\":\"TARJETA\"}")).andExpect(status().isOk());
        assertVentasHoy("24.20", 2);

        MvcResult resumen = mockMvc.perform(json(get("/api/informes/resumen"), admin, null))
                .andExpect(jsonPath("$.semana.length()").value(7)).andExpect(jsonPath("$.masVendidos[0].nombre").value("Raxo"))
                .andExpect(jsonPath("$.masVendidos[0].unidades").value(3)).andExpect(jsonPath("$.mesasAbiertas").value(0))
                .andExpect(jsonPath("$.ultimoCierre").isEmpty()).andReturn();
        assertImporte(resumen, "$.mismoDiaSemanaPasada.total", "0");
    }

    @Test
    void informes_soloElDueno_yConUnPeriodoRazonable() throws Exception {
        for (String ruta : List.of("resumen", "ventas?desde=2026-01-01&hasta=2026-01-31", "facturas.csv?desde=2026-01-01&hasta=2026-01-31"))
            mockMvc.perform(json(get("/api/informes/" + ruta), encargado, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/informes/ventas?desde=2026-02-01&hasta=2026-01-01"), admin, null)).andExpect(status().isBadRequest());
        mockMvc.perform(json(get("/api/informes/ventas?desde=2020-01-01&hasta=2026-01-01"), admin, null)).andExpect(status().isBadRequest());
        mockMvc.perform(json(get("/api/informes/ventas?desde=ayer&hasta=2026-01-01"), admin, null)).andExpect(status().isBadRequest());
        mockMvc.perform(json(get("/api/informes/ventas?desde=2026-02-01&hasta=2026-02-28"), admin, null)).andExpect(jsonPath("$.dias.length()").value(28))
                .andExpect(jsonPath("$.ventas").value(0));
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

    /** Envía ahora lo pendiente de este restaurante al simulador (cada vez con un emisor nuevo: sin tiempo de espera). */
    private void enviarA(SimuladorAeat aeat) {
        new VerifactuEnvio(registroRepository, restauranteRepository, tenantRunner, aeat.url(), HttpClient.newHttpClient(),
                Clock.systemUTC()).enviar(r.getId());
    }

    private BigDecimal totalCaja() throws Exception {
        return new BigDecimal(leer(mockMvc.perform(json(get("/api/caja/hoy"), admin, null)).andReturn(), "$.totalGeneral"));
    }

    @Test
    void completaAlCobrar_esF1EnSuSerie_yAlDevolverlaSaleUnaR1() throws Exception {
        pedir(1, 2);
        MvcResult pago = mockMvc.perform(json(post("/api/cobro/pagar"), camarero, "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\","
                        + "\"importe\":22.00,\"numeroTicket\":7,\"cliente\":" + CLIENTE + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipoFactura").value("F1"))
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1F-000001"))
                .andExpect(jsonPath("$.cliente.identificacion").value("B12345674"))
                .andReturn();
        String completa = leer(pago, "$.id");

        // La próxima simplificada no se salta números: la F lleva su propia cuenta.
        cobrarMesa(2);
        assertThat(cadena().getLast().getNumSerieFactura()).isEqualTo("TPV1-000001");

        mockMvc.perform(json(post("/api/cobro/tickets/" + completa + "/devolucion"), encargado, "{\"metodoPago\":\"TARJETA\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipoFactura").value("R1"))
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1FR-000001"))
                .andExpect(jsonPath("$.cliente.nombre").value("Cliente SL"))
                .andExpect(jsonPath("$.totalConIva").value(-22.0));
        mockMvc.perform(json(get("/api/cobro/clientes?nif=b12345674"), camarero, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.domicilio").value("Rúa do Cliente 5"));
        mockMvc.perform(json(get("/api/cobro/clientes?nif=12345678Z"), camarero, null)).andExpect(status().isNotFound());

        assertThat(cadena()).extracting(RegistroFacturacion::getTipoFactura).containsExactly("F1", "F2", "R1");
        assertCadenaIntegra(cadena());
        try (SimuladorAeat aeat = new SimuladorAeat()) {
            enviarA(aeat);
        }
        assertThat(cadena()).allMatch(g -> g.getEstado() == EstadoRegistro.ACEPTADO);
    }

    @Test
    void canje_correccionDelCliente_yAnulaciones_conLaCajaYLaCadenaCuadradas() throws Exception {
        String simplificada = cobrarMesa(1);
        // El camarero canjea; corregir y anular son del encargado.
        String f3 = leer(mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/completa"), camarero, conCliente(CLIENTE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipoFactura").value("F3"))
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1F-000001"))
                .andExpect(jsonPath("$.sustituye").value("TPV1-000001"))
                .andExpect(jsonPath("$.lineas.length()").value(2)).andReturn(), "$.id");
        String anular = "{\"motivo\":\"Era una prueba\",\"metodoPago\":\"TARJETA\"}";
        mockMvc.perform(json(post("/api/cobro/tickets/" + f3 + "/cliente"), camarero, conCliente(CLIENTE))).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/cobro/tickets/" + f3 + "/anular"), camarero, anular)).andExpect(status().isForbidden());
        assertThat(totalCaja()).isEqualByComparingTo("24.20");

        // Sobre la simplificada canjeada ya no se puede hacer nada.
        String canjeada = "La factura TPV1-000001 se canjeó por la TPV1F-000001: abre esa.";
        mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/devolucion"), encargado, "{\"metodoPago\":\"TARJETA\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(canjeada));
        mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/anular"), encargado, anular))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(canjeada));
        mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/completa"), camarero, conCliente(CLIENTE)))
                .andExpect(status().isBadRequest());

        String corregida = leer(mockMvc.perform(json(post("/api/cobro/tickets/" + f3 + "/cliente"), encargado,
                        conCliente(cliente("NIF_IVA", "PT 123 456 789", "pt"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1F-000002"))
                .andExpect(jsonPath("$.sustituye").value("TPV1-000001"))
                .andExpect(jsonPath("$.cliente.identificacion").value("PT123456789")).andReturn(), "$.id");
        mockMvc.perform(json(get("/api/cobro/tickets/" + f3), encargado, null))
                .andExpect(jsonPath("$.fechaAnulacion").isNotEmpty()).andExpect(jsonPath("$.motivoAnulacion").value("Datos del cliente corregidos"));
        assertThat(totalCaja()).isEqualByComparingTo("24.20");

        // Anular el canje devuelve su valor a la simplificada; anular la simplificada saca el dinero de la caja.
        mockMvc.perform(json(post("/api/cobro/tickets/" + corregida + "/anular"), encargado, anular)).andExpect(status().isOk());
        mockMvc.perform(json(post("/api/cobro/tickets/" + corregida + "/anular"), encargado, anular)).andExpect(status().isBadRequest());
        assertThat(totalCaja()).isEqualByComparingTo("24.20");
        mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/anular"), encargado, anular)).andExpect(status().isOk());
        assertThat(totalCaja()).isEqualByComparingTo("0");
        mockMvc.perform(json(get("/api/caja/hoy"), admin, null)).andExpect(jsonPath("$.numPagos").value(1));

        assertThat(cadena()).extracting(RegistroFacturacion::getNumSerieFactura, RegistroFacturacion::getOperacion).containsExactly(
                org.assertj.core.groups.Tuple.tuple("TPV1-000001", OperacionRegistro.ALTA),
                org.assertj.core.groups.Tuple.tuple("TPV1F-000001", OperacionRegistro.ALTA),
                org.assertj.core.groups.Tuple.tuple("TPV1F-000001", OperacionRegistro.ANULACION),
                org.assertj.core.groups.Tuple.tuple("TPV1F-000002", OperacionRegistro.ALTA),
                org.assertj.core.groups.Tuple.tuple("TPV1F-000002", OperacionRegistro.ANULACION),
                org.assertj.core.groups.Tuple.tuple("TPV1-000001", OperacionRegistro.ANULACION));
        assertCadenaIntegra(cadena());
        try (SimuladorAeat aeat = new SimuladorAeat()) {
            enviarA(aeat);
            assertThat(cadena()).allMatch(g -> g.getEstado() == EstadoRegistro.ACEPTADO);
            assertThat(aeat.facturas).hasSize(3).containsValue("Anulada").doesNotContainValue("Correcta");
        }
    }

    @Test
    void registroRechazado_seCorrigeYSeReenvia_yElOriginalNoSeToca() throws Exception {
        String simplificada = cobrarMesa(1);
        mockMvc.perform(json(post("/api/cobro/tickets/" + simplificada + "/completa"), camarero, conCliente(CLIENTE))).andExpect(status().isCreated());
        try (SimuladorAeat aeat = new SimuladorAeat()) {
            Long pendiente = cadena().getLast().getId();
            assertThatThrownBy(() -> verifactuService.reenviar(r.getId(), pendiente, false))
                    .isInstanceOf(RestauranteException.class).hasMessageContaining("pendiente");

            aeat.noCensados = Set.of("B12345674");
            enviarA(aeat);
            RegistroFacturacion rechazado = cadena().getLast();
            assertThat(rechazado.getError()).startsWith("1193:");
            assertThat(verifactuService.resumen(r.getId()).porCorregir()).singleElement()
                    .satisfies(g -> assertThat(g.clienteNif()).isEqualTo("B12345674"));
            Long aceptado = cadena().getFirst().getId();
            assertThatThrownBy(() -> verifactuService.reenviar(r.getId(), aceptado, false)).hasMessageContaining("ya aceptó");

            // Tal cual la vuelve a rechazar, y sigue sin existir para la AEAT: otra vez X.
            verifactuService.reenviar(r.getId(), rechazado.getId(), false);
            enviarA(aeat);
            assertThat(cadena().getLast().getXml()).contains("<sum1:RechazoPrevio>X</sum1:RechazoPrevio>");
            assertThat(cadena().getLast().getEstado()).isEqualTo(EstadoRegistro.RECHAZADO);
            assertThatThrownBy(() -> verifactuService.reenviar(r.getId(), rechazado.getId(), true)).hasMessageContaining("posterior");

            var resumen = verifactuService.reenviar(r.getId(), cadena().getLast().getId(), true);
            assertThat(resumen.porCorregir()).isEmpty();
            enviarA(aeat);
            RegistroFacturacion corregido = cadena().getLast();
            assertThat(corregido.getOperacion()).isEqualTo(OperacionRegistro.SUBSANACION);
            assertThat(corregido.getXml()).contains("<sum1:IDType>07</sum1:IDType>").contains("<sum1:RechazoPrevio>X</sum1:RechazoPrevio>");
            assertThat(corregido.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
            assertThat(cadena().get(1)).satisfies(g -> {
                assertThat(g.getEstado()).isEqualTo(EstadoRegistro.RECHAZADO);
                assertThat(g.getHuella()).isEqualTo(rechazado.getHuella());
                assertThat(g.getXml()).isEqualTo(rechazado.getXml());
            });
        }
        assertCadenaIntegra(cadena());
    }

    @Test
    void anularUnaFacturaQueLaAeatRechazo_loDiceEnElRegistro() throws Exception {
        String factura = cobrarMesa(1);
        try (SimuladorAeat aeat = new SimuladorAeat()) {
            aeat.incorrectos = Set.of("TPV1-000001");
            enviarA(aeat);
            aeat.incorrectos = Set.of();
            mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/anular"), encargado,
                    "{\"motivo\":\"Duplicada\",\"metodoPago\":\"TARJETA\"}")).andExpect(status().isOk());
            enviarA(aeat);
        }
        assertThat(cadena().getLast().getXml()).contains("<sum1:SinRegistroPrevio>S</sum1:SinRegistroPrevio>");
        assertThat(cadena().getLast().getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
        assertThat(verifactuService.resumen(r.getId()).porCorregir()).isEmpty();
    }

    @Test
    void dosCanjesALaVez_emitenUnaSolaCompleta() throws Exception {
        String factura = cobrarMesa(1);
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Integer>> canjes = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) canjes.add(hilos.submit(() -> {
            salida.await();
            return mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/completa"), camarero, conCliente(CLIENTE)))
                    .andReturn().getResponse().getStatus();
        }));
        salida.countDown();
        List<Integer> estados = new java.util.ArrayList<>();
        for (Future<Integer> c : canjes) estados.add(c.get(30, TimeUnit.SECONDS));
        hilos.shutdown();
        assertThat(estados).containsExactlyInAnyOrder(201, 400);
        assertThat(cadena()).hasSize(2);
    }

    @Test
    void cuentaDeMasDe3000_necesitaCliente_salvoSiYaSeCobroSinConexion() throws Exception {
        pedir(1, 280); // 3.080 €
        String pago = "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":3080.00";
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero, pago + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("3.000")));
        assertThat(totalCaja()).isEqualByComparingTo("0");
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero, pago + ",\"cliente\":" + CLIENTE + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.numeroCompleto").value("TPV1F-000001"));

        pedir(2, 280);
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero, pago.replace(":1,", ":2,") + ",\"numeroTicket\":1,\"fechaHoraCliente\":\""
                        + java.time.LocalDateTime.now().minus(Duration.ofMinutes(5)).withNano(0) + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.numeroCompleto").value("TPV1-000001"));
    }

    @Test
    void clienteMalPuesto_noSeEmiteNada() throws Exception {
        String factura = cobrarMesa(1);
        for (String mal : List.of(cliente("NIF", "B12345678", null), cliente("PASAPORTE", "X123", null), cliente("PASAPORTE", "X123", "ES"),
                cliente("NIF_IVA", "123456789", "US"), cliente("DOCUMENTO", "X<1>", "FR")))
            mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/completa"), camarero, conCliente(mal))).andExpect(status().isBadRequest());

        // Los datos del cliente van en el último pago, no en uno parcial.
        pedir(2, 2);
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero, "{\"mesaNumero\":2,\"metodoPago\":\"TARJETA\",\"importe\":5.00,\"cliente\":"
                + CLIENTE + "}")).andExpect(status().isBadRequest());

        // Con una devolución ya no se canjea ni se anula.
        String linea = leer(mockMvc.perform(json(get("/api/cobro/tickets/" + factura), encargado, null)).andReturn(), "$.lineas[0].lineaId");
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/devolucion"), encargado,
                "{\"metodoPago\":\"EFECTIVO\",\"lineas\":[{\"lineaId\":" + linea + ",\"cantidad\":1}]}")).andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/completa"), camarero, conCliente(CLIENTE))).andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/anular"), encargado,
                "{\"motivo\":\"x\",\"metodoPago\":\"EFECTIVO\"}")).andExpect(status().isBadRequest());
        assertThat(cadena()).extracting(RegistroFacturacion::getTipoFactura).containsExactly("F2", "R5");
    }

    @Test
    void sinNif_noHayFacturaCompleta() throws Exception {
        Restaurante sinNif = restauranteRepository.findById(r.getId()).orElseThrow();
        sinNif.cambiarDatosFiscales(null, null, null);
        restauranteRepository.save(sinNif);
        String factura = cobrarMesa(1);
        mockMvc.perform(json(post("/api/cobro/tickets/" + factura + "/completa"), camarero, conCliente(CLIENTE)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("datos fiscales")));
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
