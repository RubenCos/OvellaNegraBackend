package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.tenant.IdempotencyFilter;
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
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Permisos por tipo de token, entrada con PIN, idempotencia y numeración de
 * tickets con toda la cadena de filtros contra la BD (MySQL local).
 */
@SpringBootTest
@AutoConfigureMockMvc
class SeguridadIntegracionTest {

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
    @Autowired private CierreCajaRepository cierreCajaRepository;
    @Autowired private MovimientoCajaRepository movimientoCajaRepository;
    @Autowired private LineaAnuladaRepository lineaAnuladaRepository;
    @Autowired private EmpleadoRepository empleadoRepository;
    @Autowired private DispositivoRepository dispositivoRepository;
    @Autowired private ZonaRepository zonaRepository;
    @Autowired private SerieTicketRepository serieTicketRepository;
    @Autowired private OperacionIdempotenteRepository operacionRepository;
    @Autowired private com.costasruben.ovellanegra.tenant.TenantRunner tenantRunner;

    private Restaurante r;
    private String admin, dispositivo;
    private Long mesaId, platoId, camareroId, encargadoId;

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

    private Long crearEmpleado(String nombre, String rol) throws Exception {
        MvcResult res = mockMvc.perform(json(post("/api/empleados"), admin,
                        "{\"nombre\":\"" + nombre + "\",\"rol\":\"" + rol + "\",\"pin\":\"1234\"}"))
                .andExpect(status().isCreated()).andReturn();
        return Long.valueOf(leer(res, "$.id"));
    }

    private String entrar(Long empleadoId, String pin) throws Exception {
        MvcResult res = mockMvc.perform(json(post("/api/auth/empleado"), dispositivo,
                        "{\"empleadoId\":" + empleadoId + ",\"pin\":\"" + pin + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return leer(res, "$.token");
    }

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        r = restauranteRepository.save(new Restaurante("Test", "test-seg-" + sufijo, "TS" + sufijo,
                passwordEncoder.encode("9999"), false));
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        mesaId = enRestaurante(() -> mesaRepository.save(Mesa.builder().numero(1).capacidad(4).build()).getId());
        platoId = enRestaurante(() -> platoRepository.save(Plato.builder().nombre("Raxo").precio(new BigDecimal("11.00"))
                .categoria(CategoriaPlato.SEGUNDO).build()).getId());

        MvcResult reg = mockMvc.perform(json(post("/api/auth/dispositivo"), null,
                        "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"9999\",\"nombre\":\"Barra\",\"tipo\":\"TPV\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dispositivo.serie").value("TPV1"))
                .andReturn();
        dispositivo = leer(reg, "$.token");
        camareroId = crearEmpleado("Ana", "CAMARERO");
        encargadoId = crearEmpleado("Xosé", "ENCARGADO");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            pagoLineaRepository.deleteAll();
            ticketRepository.deleteAll();
            cierreCajaRepository.deleteAll();
            movimientoCajaRepository.deleteAll();
            lineaAnuladaRepository.deleteAll();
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

    @Test
    void dispositivoSinEmpleado_soloPuedeVerQuienEntra() throws Exception {
        mockMvc.perform(json(get("/api/dispositivo/empleados"), dispositivo, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].pinHash").doesNotExist());
        mockMvc.perform(json(get("/api/mesas"), dispositivo, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/empleados"), dispositivo, null)).andExpect(status().isForbidden());
    }

    @Test
    void cors_elAppDeOtroOrigenPuedeLeerLos401_yUnOrigenAjenoNoPasa() throws Exception {
        // La app Tauri es otro origen: sin cabeceras CORS en el 401, un token caducado le parecería un fallo de red.
        mockMvc.perform(get("/api/zonas").header("Origin", "http://tauri.localhost"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://tauri.localhost"));
        mockMvc.perform(json(get("/api/empleados"), dispositivo, null).header("Origin", "http://tauri.localhost"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://tauri.localhost"));
        mockMvc.perform(options("/api/comandas").header("Origin", "http://tauri.localhost")
                        .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://tauri.localhost"));
        mockMvc.perform(get("/api/zonas").header("Origin", "http://malo.example"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    private String registrar(String nombre, String tipo) throws Exception {
        return leer(mockMvc.perform(json(post("/api/auth/dispositivo"), null, "{\"codigo\":\"" + r.getCodigo()
                + "\",\"pin\":\"9999\",\"nombre\":\"" + nombre + "\",\"tipo\":\"" + tipo + "\"}")).andExpect(status().isCreated()).andReturn(), "$.token");
    }

    private static final String PUENTE = "{\"activo\":true,\"direcciones\":[\"192.168.1.20\",\"10.0.0.4\"]}";

    @Test
    void red_todosLosEquiposDelLocalCompartenClave_yElEncargadoEligeElPuente() throws Exception {
        String cocina = registrar("Cocina", "COCINA");
        String clave = leer(mockMvc.perform(json(get("/api/dispositivo/red"), dispositivo, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.serie").value("TPV1")).andExpect(jsonPath("$.nombre").value("Barra"))
                .andExpect(jsonPath("$.puente").doesNotExist()).andReturn(), "$.clave");
        assertThat(java.util.Base64.getDecoder().decode(clave)).hasSize(32);

        mockMvc.perform(json(put("/api/red/puente"), entrar(encargadoId, "1234"), PUENTE)).andExpect(status().isOk());
        mockMvc.perform(json(get("/api/dispositivo/red"), cocina, null)).andExpect(jsonPath("$.clave").value(clave))
                .andExpect(jsonPath("$.tipo").value("COCINA")).andExpect(jsonPath("$.puente.serie").value("TPV1"))
                .andExpect(jsonPath("$.puente.direcciones[1]").value("10.0.0.4"));

        // El router le cambia la dirección: lo dice él, y solo él.
        String otra = "{\"activo\":true,\"direcciones\":[\"192.168.1.77\"]}";
        mockMvc.perform(json(put("/api/dispositivo/red"), dispositivo, otra)).andExpect(status().isOk());
        mockMvc.perform(json(put("/api/dispositivo/red"), cocina, PUENTE)).andExpect(status().isBadRequest());
        mockMvc.perform(json(get("/api/dispositivo/red"), cocina, null)).andExpect(jsonPath("$.puente.direcciones[0]").value("192.168.1.77"));

        mockMvc.perform(json(put("/api/red/puente"), entrar(encargadoId, "1234"), "{\"activo\":false,\"direcciones\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.puente").doesNotExist());
    }

    @Test
    void red_alDarDeBajaUnEquipoCambiaLaClave_yOtroRestauranteTieneLaSuya() throws Exception {
        String cocina = registrar("Cocina", "COCINA");
        String antes = leer(mockMvc.perform(json(get("/api/dispositivo/red"), cocina, null)).andReturn(), "$.clave");
        mockMvc.perform(json(put("/api/red/puente"), entrar(encargadoId, "1234"), PUENTE)).andExpect(status().isOk());
        Long tpv = enRestaurante(() -> dispositivoRepository.findAllByOrderByFechaAltaAsc().getFirst().getId());

        mockMvc.perform(json(patch("/api/dispositivos/" + tpv + "?activo=false"), admin, null)).andExpect(status().isOk());
        String despues = leer(mockMvc.perform(json(get("/api/dispositivo/red"), cocina, null))
                .andExpect(jsonPath("$.puente").doesNotExist()).andReturn(), "$.clave");
        assertThat(despues).isNotEqualTo(antes);
        mockMvc.perform(json(get("/api/dispositivo/red"), dispositivo, null)).andExpect(status().isUnauthorized());
        // Volver a apagarlo no es otra baja.
        mockMvc.perform(json(patch("/api/dispositivos/" + tpv + "?activo=false"), admin, null)).andExpect(status().isOk());
        mockMvc.perform(json(get("/api/dispositivo/red"), cocina, null)).andExpect(jsonPath("$.clave").value(despues));

        Restaurante otro = restauranteRepository.save(new Restaurante("Otro", r.getSlug() + "b", r.getCodigo() + "B", passwordEncoder.encode("9999"), false));
        try {
            String suyo = leer(mockMvc.perform(json(post("/api/auth/dispositivo"), null, "{\"codigo\":\"" + otro.getCodigo()
                    + "\",\"pin\":\"9999\",\"nombre\":\"TPV\",\"tipo\":\"TPV\"}")).andReturn(), "$.token");
            assertThat(leer(mockMvc.perform(json(get("/api/dispositivo/red"), suyo, null)).andReturn(), "$.clave")).isNotIn(antes, despues);
        } finally {
            tenantRunner.enTenant(otro.getId(), () -> { dispositivoRepository.deleteAll(); return null; });
            restauranteRepository.delete(restauranteRepository.findById(otro.getId()).orElseThrow());
        }
    }

    @Test
    void red_niElDuenoNiUnCamareroNiUnaDireccionRara() throws Exception {
        mockMvc.perform(json(get("/api/dispositivo/red"), admin, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/dispositivo/red"), entrar(camareroId, "1234"), null)).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/red/puente"), entrar(camareroId, "1234"), PUENTE)).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/red/puente"), admin, PUENTE)).andExpect(status().isForbidden());
        for (String mala : new String[]{"evil.com", "192.168.1.300", "1.2.3", "1.2.3.4.", "1.2.3.4,5.6.7.8"})
            mockMvc.perform(json(put("/api/red/puente"), entrar(encargadoId, "1234"), "{\"activo\":true,\"direcciones\":[\"" + mala + "\"]}"))
                    .andExpect(status().isBadRequest());
    }

    @Test
    void registrarDispositivo_conPinMalo_devuelve401() throws Exception {
        mockMvc.perform(json(post("/api/auth/dispositivo"), null,
                        "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"0000\",\"nombre\":\"X\",\"tipo\":\"TPV\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void empleado_trabajaPeroSoloElEncargadoCierraLaCaja() throws Exception {
        String camarero = entrar(camareroId, "1234");
        String encargado = entrar(encargadoId, "1234");
        String cierre = "{\"efectivoContado\":150,\"fondoCaja\":150}";

        mockMvc.perform(json(get("/api/mesas"), camarero, null)).andExpect(status().isOk());
        mockMvc.perform(json(get("/api/empleados"), camarero, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/auth/empleado"), camarero, "{\"empleadoId\":1,\"pin\":\"1234\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/caja/cierre"), camarero, cierre)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/caja/cierre"), encargado, cierre))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.responsable").value("Xosé"));
    }

    @Test
    void caja_movimientosYArqueoCiego_segunQuienLlama() throws Exception {
        String camarero = entrar(camareroId, "1234");
        String encargado = entrar(encargadoId, "1234");
        String salida = "{\"tipo\":\"SALIDA\",\"importe\":20,\"concepto\":\"Proveedor pan\"}";

        mockMvc.perform(json(post("/api/caja/movimientos"), camarero, salida)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/caja/movimientos"), encargado, salida))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.empleado").value("Xosé"));

        // Solo el dueño activa el arqueo ciego.
        mockMvc.perform(json(patch("/api/config/caja"), encargado, "{\"arqueoCiego\":true}")).andExpect(status().isForbidden());
        mockMvc.perform(json(patch("/api/config/caja"), admin, "{\"arqueoCiego\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.arqueoCiego").value(true));

        mockMvc.perform(json(get("/api/caja/hoy"), encargado, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciego").value(true))
                .andExpect(jsonPath("$.totalEfectivo").doesNotExist())
                .andExpect(jsonPath("$.salidas").value(20.0));
        mockMvc.perform(json(get("/api/caja/hoy"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciego").value(false))
                .andExpect(jsonPath("$.efectivoNeto").value(-20.0));
    }

    @Test
    void caja_losZSeNumeranPorRestaurante_yConMesaAbiertaHayQueConfirmar() throws Exception {
        String encargado = entrar(encargadoId, "1234");
        String cierre = "{\"efectivoContado\":150,\"fondoCaja\":150}";

        // Este restaurante es nuevo: su primer Z es el 1 aunque otros restaurantes de la BD ya tengan cierres.
        mockMvc.perform(json(post("/api/caja/cierre"), encargado, cierre))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.numero").value(1));

        enRestaurante(() -> {
            Mesa m = mesaRepository.findById(mesaId).orElseThrow();
            m.setEstado(EstadoMesa.OCUPADA);
            return mesaRepository.save(m);
        });
        mockMvc.perform(json(post("/api/caja/cierre"), encargado, cierre))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mesasAbiertas[0].numero").value(1));
        MvcResult z2 = mockMvc.perform(json(post("/api/caja/cierre"), encargado,
                        "{\"fondoCaja\":150,\"recuento\":{\"100\":1,\"50\":1},\"forzar\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numero").value(2))
                .andExpect(jsonPath("$.efectivoContado").value(150.0))
                .andExpect(jsonPath("$.forzadoPor").value("Xosé"))
                .andReturn();

        mockMvc.perform(json(get("/api/caja/cierres/" + leer(z2, "$.id")), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.informe.mesasAbiertas[0].estado").value("OCUPADA"))
                .andExpect(jsonPath("$.recuento['100']").value(1));
    }

    @Test
    void pinMalTresVeces_bloqueaAunqueLuegoAcierte() throws Exception {
        String malo = "{\"empleadoId\":" + camareroId + ",\"pin\":\"0000\"}";
        mockMvc.perform(json(post("/api/auth/empleado"), dispositivo, malo)).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/auth/empleado"), dispositivo, malo)).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/auth/empleado"), dispositivo, malo)).andExpect(status().isLocked());
        mockMvc.perform(json(post("/api/auth/empleado"), dispositivo, "{\"empleadoId\":" + camareroId + ",\"pin\":\"1234\"}"))
                .andExpect(status().isLocked());
    }

    @Test
    void comandaReenviada_seCreaUnaVez_yElCobroCompletoLlevaNumeroDeSerie() throws Exception {
        String camarero = entrar(camareroId, "1234");
        String comanda = "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":2}]}";

        MvcResult primera = mockMvc.perform(json(post("/api/comandas"), camarero, comanda)
                        .header(IdempotencyFilter.CABECERA, "cola-1"))
                .andExpect(status().isCreated()).andReturn();
        mockMvc.perform(json(post("/api/comandas"), camarero, comanda).header(IdempotencyFilter.CABECERA, "cola-1"))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyFilter.REPETIDA, "true"))
                .andExpect(jsonPath("$.id").value(Long.valueOf(leer(primera, "$.id"))));
        assertThat(enRestaurante(() -> comandaRepository.count())).isEqualTo(1);
        String lineaId = leer(primera, "$.lineas[0].id");

        // 2 × 10 € + 10 % IVA = 22 €: un pago parcial no numera, el que completa sí.
        mockMvc.perform(json(post("/api/cobro/ticket/1"), camarero, null)).andExpect(status().isOk());
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                        "{\"mesaNumero\":1,\"metodoPago\":\"EFECTIVO\",\"importe\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numeroCompleto").doesNotExist())
                .andExpect(jsonPath("$.ultimoRecibo.empleadoNombre").value("Ana"));
        mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                        "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":17,\"lineas\":[{\"lineaId\":" + lineaId + ",\"cantidad\":2}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true))
                .andExpect(jsonPath("$.numeroCompleto").value("TPV1-000001"));
    }

    @Test
    void cobroSinConexion_reenviado_unSoloPago_conElNumeroYLaHoraDelTpv() throws Exception {
        String camarero = entrar(camareroId, "1234");
        String hace30 = java.time.LocalDateTime.now().minusMinutes(30).withNano(0).toString();
        mockMvc.perform(json(post("/api/comandas"), camarero, "{\"mesaId\":" + mesaId + ",\"creadaSinConexion\":true,\"fechaHoraCliente\":\""
                        + hace30 + "\",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":2}]}").header(IdempotencyFilter.CABECERA, "cola-c"))
                .andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/cobro/ticket/1"), camarero, null).header(IdempotencyFilter.CABECERA, "cola-t"))
                .andExpect(status().isOk());

        String pago = "{\"mesaNumero\":1,\"metodoPago\":\"EFECTIVO\",\"importe\":22,\"numeroTicket\":7,\"fechaHoraCliente\":\"" + hace30 + "\"}";
        for (int vez = 0; vez < 2; vez++) {
            mockMvc.perform(json(post("/api/cobro/pagar"), camarero, pago).header(IdempotencyFilter.CABECERA, "cola-p"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagado").value(true))
                    .andExpect(jsonPath("$.numeroCompleto").value("TPV1-000007"))
                    .andExpect(jsonPath("$.ultimoRecibo.fecha").value(hace30))
                    .andExpect(jsonPath("$.ultimoRecibo.sinConexion").value(true));
        }
        assertThat(enRestaurante(() -> pagoLineaRepository.count())).isEqualTo(1);
        assertThat(enRestaurante(() -> mesaRepository.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);

        // Al volver a entrar, el TPV sabe por dónde va su serie.
        mockMvc.perform(json(post("/api/auth/empleado"), dispositivo, "{\"empleadoId\":" + camareroId + ",\"pin\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ultimoTicket").value(7));
        // La caja lo cuenta (llegó ahora) y lo enseña con su hora real.
        mockMvc.perform(json(get("/api/caja/hoy"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagos[0].fecha").value(hace30))
                .andExpect(jsonPath("$.pagos[0].sinConexion").value(true));
    }

    @Test
    void cuentaAPartesIguales_sinDesglose_liberaLaMesaAlCompletar() throws Exception {
        String camarero = entrar(camareroId, "1234");
        mockMvc.perform(json(post("/api/comandas"), camarero,
                        "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":2}]}"))
                .andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/cobro/ticket/1"), camarero, null)).andExpect(status().isOk());

        // 22 € entre 3: 7,33 + 7,33 + 7,34, sin decir qué platos paga cada uno.
        for (String parte : new String[]{"7.33", "7.33"}) {
            mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                            "{\"mesaNumero\":1,\"metodoPago\":\"EFECTIVO\",\"importe\":" + parte + "}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.pagado").value(false));
        }
        assertThat(enRestaurante(() -> mesaRepository.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.ESPERANDO_COBRO);

        mockMvc.perform(json(post("/api/cobro/pagar"), camarero,
                        "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":7.34}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagado").value(true))
                .andExpect(jsonPath("$.metodoPago").value("MIXTO"))
                .andExpect(jsonPath("$.ultimoRecibo.lineas[0].cantidad").value(2));
        assertThat(enRestaurante(() -> mesaRepository.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);
    }

    @Test
    void dosTpvSacanLaCuentaALaVez_unSoloTicketYSinBloqueos() throws Exception {
        String camarero = entrar(camareroId, "1234");
        mockMvc.perform(json(post("/api/comandas"), camarero,
                        "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":1}]}"))
                .andExpect(status().isCreated());

        java.util.concurrent.ExecutorService hilos = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            java.util.List<java.util.concurrent.Future<Integer>> respuestas = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++)
                respuestas.add(hilos.submit(() -> mockMvc.perform(json(post("/api/cobro/ticket/1"), camarero, null))
                        .andReturn().getResponse().getStatus()));
            for (var r : respuestas) assertThat(r.get()).isEqualTo(200);
        } finally {
            hilos.shutdown();
        }
        assertThat(enRestaurante(() -> ticketRepository.findByMesaId(mesaId))).hasSize(1);
    }

    @Test
    void anularLinea_elCamareroSoloLoPendiente_yElEncargadoConMotivo() throws Exception {
        String camarero = entrar(camareroId, "1234");
        String encargado = entrar(encargadoId, "1234");
        MvcResult res = mockMvc.perform(json(post("/api/comandas"), camarero,
                        "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":3}]}"))
                .andExpect(status().isCreated()).andReturn();
        String comandaId = leer(res, "$.id"), lineaId = leer(res, "$.lineas[0].id");
        String anular = "/api/comandas/" + comandaId + "/lineas/" + lineaId + "/anular";

        mockMvc.perform(json(post(anular), camarero, "{\"cantidad\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lineas[0].cantidad").value(2));

        mockMvc.perform(json(patch("/api/comandas/" + comandaId + "/lineas/" + lineaId + "/estado?estado=EN_PREPARACION"), encargado, null))
                .andExpect(status().isOk());
        mockMvc.perform(json(post(anular), camarero, "{\"cantidad\":1,\"motivo\":\"Cambio\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(post(anular), encargado, "{\"cantidad\":2}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post(anular), encargado, "{\"cantidad\":2,\"motivo\":\"Se ha ido el cliente\"}"))
                .andExpect(status().isNoContent());

        assertThat(enRestaurante(() -> mesaRepository.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);
        assertThat(enRestaurante(() -> lineaAnuladaRepository.findAll()))
                .extracting(a -> a.getCantidad() + " " + a.getEmpleadoNombre() + " " + a.getEstadoPrevio())
                .containsExactly("1 Ana PENDIENTE", "2 Xosé EN_PREPARACION");
    }

    @Test
    void cocina_enviarConCursos_empezarDespacharServirYMarchar() throws Exception {
        String camarero = entrar(camareroId, "1234");
        MvcResult res = mockMvc.perform(json(post("/api/comandas"), camarero,
                        "{\"mesaId\":" + mesaId + ",\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":1,\"curso\":\"PRIMERO\"},"
                                + "{\"platoId\":" + platoId + ",\"cantidad\":2,\"curso\":\"SEGUNDO\"}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lineas[0].retenida").value(false))
                .andExpect(jsonPath("$.lineas[0].horaMarcha").exists())
                .andExpect(jsonPath("$.lineas[1].retenida").value(true))
                .andReturn();
        String comanda = "/api/comandas/" + leer(res, "$.id");
        String primero = leer(res, "$.lineas[0].id"), segundo = leer(res, "$.lineas[1].id");

        // Lo que espera no se puede empezar.
        mockMvc.perform(json(post(comanda + "/lineas/estado"), camarero, "{\"lineaIds\":[" + segundo + "],\"estado\":\"EN_PREPARACION\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post(comanda + "/lineas/estado"), camarero, "{\"lineaIds\":[" + primero + "],\"estado\":\"EN_PREPARACION\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EN_PREPARACION"));
        // Servir antes de que esté listo no hace nada.
        mockMvc.perform(json(patch(comanda + "/entregar?responsable=COCINA"), camarero, null)).andExpect(status().isBadRequest());
        mockMvc.perform(json(post(comanda + "/lineas/estado"), camarero, "{\"lineaIds\":[" + primero + "],\"estado\":\"LISTA\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(json(patch(comanda + "/entregar?responsable=COCINA"), camarero, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lineas[0].entregada").value(true));

        mockMvc.perform(json(post(comanda + "/marchar?curso=SEGUNDO"), camarero, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lineas[1].retenida").value(false))
                .andExpect(jsonPath("$.lineas[1].horaMarcha").exists());
        mockMvc.perform(json(post(comanda + "/marchar?curso=SEGUNDO"), camarero, null)).andExpect(status().isBadRequest());
    }

    @Test
    void plano_loGuardaElAdminYLoLeeElTpv() throws Exception {
        String camarero = entrar(camareroId, "1234");
        MvcResult zona = mockMvc.perform(json(post("/api/zonas"), admin, "{\"nombre\":\"Terraza\"}"))
                .andExpect(status().isCreated()).andReturn();
        String plano = "[{\"numero\":7,\"capacidad\":2,\"forma\":\"REDONDA\",\"posX\":10,\"posY\":15}]";
        String ruta = "/api/zonas/" + leer(zona, "$.id") + "/mesas";

        mockMvc.perform(json(put(ruta), camarero, plano)).andExpect(status().isForbidden());
        mockMvc.perform(json(put(ruta), admin, plano)).andExpect(status().isOk());
        mockMvc.perform(json(get("/api/zonas"), camarero, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("Terraza"))
                .andExpect(jsonPath("$[0].mesas[0].numero").value(7))
                .andExpect(jsonPath("$[0].mesas[0].forma").value("REDONDA"));
    }

    @Test
    void marca_laCambiaElDueno_laVeElDispositivoYLaCartaPublica_yNoAdmiteImagenesDeFuera() throws Exception {
        String logo = "/uploads/" + r.getId() + "/logos/logo-1234abcd.png";
        String cuerpo = "{\"nombre\":\"Casa Pepe\",\"logoUrl\":\"" + logo + "\",\"color\":\"#1F6B4F\"}";
        String camarero = entrar(camareroId, "1234");
        mockMvc.perform(json(patch("/api/config/marca"), camarero, cuerpo)).andExpect(status().isForbidden());
        mockMvc.perform(json(patch("/api/config/marca"), admin, cuerpo)).andExpect(status().isOk()).andExpect(jsonPath("$.logoUrl").value(logo));
        mockMvc.perform(json(get("/api/config/marca"), dispositivo, null)).andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Casa Pepe"));
        mockMvc.perform(get("/api/public/" + r.getSlug() + "/marca")).andExpect(status().isOk()).andExpect(jsonPath("$.color").value("#1F6B4F"));
        mockMvc.perform(json(get("/api/caja/hoy"), admin, null)).andExpect(jsonPath("$.restaurante").value("Casa Pepe"));

        for (String malo : java.util.List.of("https://otro.example/logo.png", "/uploads/1/logos/ajeno.png", "/uploads/" + r.getId() + "/logos/../../1/x.png",
                "javascript:alert(1)"))
            mockMvc.perform(json(patch("/api/config/marca"), admin, "{\"nombre\":\"X\",\"logoUrl\":\"" + malo + "\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(patch("/api/config/marca"), admin, "{\"nombre\":\" \"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(patch("/api/config/marca"), admin, "{\"nombre\":\"X\",\"color\":\"rojo\"}")).andExpect(status().isBadRequest());
        // Quitar logo y color.
        mockMvc.perform(json(patch("/api/config/marca"), admin, "{\"nombre\":\"Casa Pepe\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").isEmpty());
        r = restauranteRepository.findById(r.getId()).orElseThrow();
    }

    @Test
    void diseno_loCambiaElDueno_loVeLaCarta_yNoAdmiteEnlacesNiImagenesDeFuera() throws Exception {
        String url = "/api/config/marca";
        String publica = "/api/public/" + r.getSlug() + "/marca";
        // Un restaurante de antes, sin nada elegido, tiene el tema de siempre.
        mockMvc.perform(get(publica)).andExpect(status().isOk())
                .andExpect(jsonPath("$.diseno.tema").value("CLASICO")).andExpect(jsonPath("$.diseno.estiloPlatos").value("LISTA"))
                .andExpect(jsonPath("$.diseno.letra").isEmpty());

        String portada = "/uploads/" + r.getId() + "/portadas/sala-1234abcd.jpg";
        String diseno = "{\"tema\":\"NOCHE\",\"colorFondo\":\"#101820\",\"letra\":\"LIBRO\",\"portadaUrl\":\"" + portada + "\",\"estiloPlatos\":\"TARJETAS\","
                + "\"bienvenida\":\" Cocina de mercado \",\"telefono\":\"981 00 00 00\",\"web\":\"https://casapepe.example\",\"instagram\":\"casa.pepe_\","
                + "\"textoCartel\":\"Pide desde aquí\",\"pieTicket\":\"¡Gracias!\\nWifi: casapepe\"}";
        mockMvc.perform(json(patch(url), entrar(camareroId, "1234"), "{\"nombre\":\"X\",\"diseno\":" + diseno + "}")).andExpect(status().isForbidden());
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"diseno\":" + diseno + "}")).andExpect(status().isOk());
        // Quien solo manda el nombre no borra el diseño.
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepa\"}")).andExpect(status().isOk());
        mockMvc.perform(get(publica)).andExpect(jsonPath("$.nombre").value("Casa Pepa"))
                .andExpect(jsonPath("$.diseno.tema").value("NOCHE")).andExpect(jsonPath("$.diseno.colorFondo").value("#101820"))
                .andExpect(jsonPath("$.diseno.letra").value("LIBRO")).andExpect(jsonPath("$.diseno.portadaUrl").value(portada))
                .andExpect(jsonPath("$.diseno.estiloPlatos").value("TARJETAS")).andExpect(jsonPath("$.diseno.bienvenida").value("Cocina de mercado"))
                .andExpect(jsonPath("$.diseno.telefono").value("981 00 00 00")).andExpect(jsonPath("$.diseno.web").value("https://casapepe.example"))
                .andExpect(jsonPath("$.diseno.instagram").value("casa.pepe_")).andExpect(jsonPath("$.diseno.textoCartel").value("Pide desde aquí"))
                .andExpect(jsonPath("$.diseno.pieTicket").value("¡Gracias!\nWifi: casapepe"));

        for (String malo : java.util.List.of("\"tema\":\"OTRO\"", "\"colorFondo\":\"red;x\"", "\"web\":\"javascript:alert(1)\"", "\"web\":\"https://x.example/ y\"",
                "\"instagram\":\"pepe/../x\"", "\"telefono\":\"llama\"", "\"pieTicket\":\"1\\n2\\n3\\n4\\n5\"", "\"bienvenida\":\"" + "a".repeat(161) + "\"",
                "\"portadaUrl\":\"/uploads/1/portadas/ajena.png\"", "\"portadaUrl\":\"https://otro.example/p.png\""))
            mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepa\",\"diseno\":{" + malo + "}}")).andExpect(status().isBadRequest());
        // Nada de lo rechazado ha tocado lo guardado, y vacío vuelve al de siempre.
        mockMvc.perform(get(publica)).andExpect(jsonPath("$.diseno.tema").value("NOCHE"));
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepa\",\"diseno\":{}}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.diseno.tema").value("CLASICO")).andExpect(jsonPath("$.diseno.portadaUrl").isEmpty());
        r = restauranteRepository.findById(r.getId()).orElseThrow();
    }

    @Test
    void cartaPropia_laCambiaElDueno_laVeElCliente_yNoSePierdeAlGuardarOtraCosa() throws Exception {
        String url = "/api/config/marca", publica = "/api/public/" + r.getSlug() + "/marca";
        mockMvc.perform(get(publica)).andExpect(status().isOk()).andExpect(jsonPath("$.carta").isEmpty());

        String foto = "/uploads/" + r.getId() + "/portadas/casa-1234abcd.jpg";
        String carta = "{\"secciones\":[{\"id\":\"picar\",\"nombre\":\" Para picar \",\"nota\":\"Al centro\",\"platoIds\":[3,1]},"
                + "{\"id\":\"horno\",\"nombre\":\"Del horno\",\"nota\":\" \",\"estilo\":\"TARJETAS\",\"platoIds\":[]}],\"nombreSugerencias\":\"Hoy recomienda Pepe\","
                + "\"casa\":{\"titulo\":\"Los de la casa\",\"texto\":\"Desde 1987.\\nHoy, sus hijos.\",\"firma\":\"Pepe\",\"fotoUrl\":\"" + foto + "\",\"horario\":\"De 13 a 16\",\"direccion\":\"Calle Real, 1\"}}";
        mockMvc.perform(json(patch(url), entrar(camareroId, "1234"), "{\"nombre\":\"X\",\"carta\":" + carta + "}")).andExpect(status().isForbidden());
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"carta\":" + carta + "}")).andExpect(status().isOk());
        // Quien guarda otra cosa (el texto del cartel, o una web anterior) no la manda, y no se pierde.
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"diseno\":{\"textoCartel\":\"Hola\"}}")).andExpect(status().isOk());
        mockMvc.perform(get(publica)).andExpect(jsonPath("$.carta.secciones.length()").value(2))
                .andExpect(jsonPath("$.carta.secciones[0].nombre").value("Para picar")).andExpect(jsonPath("$.carta.secciones[0].platoIds[0]").value(3))
                .andExpect(jsonPath("$.carta.secciones[1].estilo").value("TARJETAS")).andExpect(jsonPath("$.carta.secciones[1].nota").isEmpty())
                .andExpect(jsonPath("$.carta.nombreSugerencias").value("Hoy recomienda Pepe"))
                .andExpect(jsonPath("$.carta.casa.texto").value("Desde 1987.\nHoy, sus hijos.")).andExpect(jsonPath("$.carta.casa.fotoUrl").value(foto));

        String seccion = "{\"id\":\"a\",\"nombre\":\"A\",\"platoIds\":[]}";
        for (String malo : java.util.List.of("\"secciones\":[{\"id\":\"a\",\"nombre\":\" \",\"platoIds\":[]}]", "\"secciones\":[{\"id\":\"a\\\"b\",\"nombre\":\"A\",\"platoIds\":[]}]",
                "\"secciones\":[{\"id\":\"a\",\"nombre\":\"" + "a".repeat(41) + "\",\"platoIds\":[]}]", "\"secciones\":[{\"id\":\"a\",\"nombre\":\"A\"}]", "\"secciones\":[null]",
                "\"secciones\":[{\"id\":\"a\",\"nombre\":\"A\",\"estilo\":\"OTRO\",\"platoIds\":[]}]", "\"secciones\":[" + String.join(",", java.util.Collections.nCopies(21, seccion)) + "]",
                "\"casa\":{\"texto\":\"" + "a".repeat(601) + "\"}", "\"casa\":{\"fotoUrl\":\"https://otro.example/p.png\"}", "\"casa\":{\"fotoUrl\":\"/uploads/1/portadas/ajena.png\"}"))
            mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"carta\":{" + malo + "}}")).andExpect(status().isBadRequest());
        // Nada de lo rechazado ha tocado lo guardado. «La casa» solo con título no cuenta nada, y vacía vuelve a la de siempre.
        mockMvc.perform(get(publica)).andExpect(jsonPath("$.carta.secciones.length()").value(2));
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"carta\":{\"secciones\":[" + seccion + "],\"casa\":{\"titulo\":\"La casa\",\"texto\":\" \"}}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.carta.secciones.length()").value(1)).andExpect(jsonPath("$.carta.casa").isEmpty());
        mockMvc.perform(json(patch(url), admin, "{\"nombre\":\"Casa Pepe\",\"carta\":{\"secciones\":[]}}")).andExpect(status().isOk()).andExpect(jsonPath("$.carta").isEmpty());
        r = restauranteRepository.findById(r.getId()).orElseThrow();
    }

    @Test
    void platos_loQueLosHaceDeLaCasa_loVeElCliente_yNoSeAlarga() throws Exception {
        String plato = "{\"nombre\":\"Codillo\",\"precio\":19.5,\"categoria\":\"SEGUNDO\"";
        String id = leer(mockMvc.perform(json(post("/api/carta"), admin, plato + ",\"deLaCasa\":true,\"historia\":\"Cuatro horas de horno\",\"maridaje\":\"un mencía\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.id");
        mockMvc.perform(get("/api/public/" + r.getSlug() + "/carta")).andExpect(jsonPath("$[?(@.id == " + id + ")].deLaCasa").value(true))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].historia").value("Cuatro horas de horno")).andExpect(jsonPath("$[?(@.id == " + id + ")].maridaje").value("un mencía"));
        // Sin decir nada del sello se respeta; los textos vacíos se quitan.
        mockMvc.perform(json(put("/api/carta/" + id), admin, plato + "}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.deLaCasa").value(true)).andExpect(jsonPath("$.historia").isEmpty());
        mockMvc.perform(json(put("/api/carta/" + id), admin, plato + ",\"deLaCasa\":false}")).andExpect(jsonPath("$.deLaCasa").value(false));
        for (String malo : java.util.List.of("\"historia\":\"" + "a".repeat(81) + "\"", "\"maridaje\":\"" + "a".repeat(61) + "\""))
            mockMvc.perform(json(put("/api/carta/" + id), admin, plato + "," + malo + "}")).andExpect(status().isBadRequest());
        // Otro plato, sin nada de esto, no lleva el sello.
        mockMvc.perform(json(post("/api/carta"), admin, "{\"nombre\":\"Agua\",\"precio\":1.8,\"categoria\":\"BEBIDA\"}")).andExpect(jsonPath("$.deLaCasa").value(false));
    }

    @Test
    void mesas_lasPoneYLasMueveSoloElDueno_yLaSalaSigueConLoSuyo() throws Exception {
        String camarero = entrar(camareroId, "1234"), estado = "/api/mesas/" + mesaId + "/estado", posicion = "/api/mesas/" + mesaId + "/posicion";
        mockMvc.perform(json(post("/api/mesas"), camarero, "{\"numero\":77,\"capacidad\":4}")).andExpect(status().isForbidden());
        mockMvc.perform(json(patch(estado).param("estado", "OCUPADA"), camarero, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(patch(posicion), camarero, "{\"posX\":10,\"posY\":10}")).andExpect(status().isForbidden());

        mockMvc.perform(json(post("/api/mesas"), admin, "{\"numero\":77,\"capacidad\":4}")).andExpect(status().isCreated());
        mockMvc.perform(json(patch(estado).param("estado", "LIBRE"), admin, null)).andExpect(status().isOk());
        mockMvc.perform(json(patch(posicion), admin, "{\"posX\":10,\"posY\":10}")).andExpect(status().isOk());
        // Lo que sí usa la sala: ver las mesas y su venta rápida.
        mockMvc.perform(json(get("/api/mesas"), camarero, null)).andExpect(status().isOk());
        mockMvc.perform(json(post("/api/mesas/barra"), camarero, null)).andExpect(status().isOk());
    }

    @Test
    void qrDeLasMesas_soloElDueno_estable_yRenovable() throws Exception {
        String camarero = entrar(camareroId, "1234");
        mockMvc.perform(json(get("/api/mesas/qr"), camarero, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/mesas/" + mesaId + "/qr"), camarero, null)).andExpect(status().isForbidden());

        // Una mesa de antes de la 1.0.11 no tiene código: se le pone al pedirlos.
        enRestaurante(() -> { mesaRepository.findById(mesaId).orElseThrow().setCodigoQr(null); return null; });
        String codigo = leer(mockMvc.perform(json(get("/api/mesas/qr"), admin, null)).andExpect(status().isOk()).andReturn(), "$[0].codigo");
        assertThat(codigo).matches("[2-9a-z]{12}");
        mockMvc.perform(json(get("/api/mesas/qr"), admin, null)).andExpect(jsonPath("$[0].codigo").value(codigo));
        String nuevo = leer(mockMvc.perform(json(post("/api/mesas/" + mesaId + "/qr"), admin, null)).andExpect(status().isOk()).andReturn(), "$.codigo");
        assertThat(nuevo).isNotEqualTo(codigo);
        // El TPV no enseña los códigos.
        assertThat(mockMvc.perform(json(get("/api/mesas"), camarero, null)).andReturn().getResponse().getContentAsString()).doesNotContain(nuevo);
    }

    @Test
    void fondoDelPlano_loPoneElDuenoYLoVeElTpv() throws Exception {
        String zona = leer(mockMvc.perform(json(post("/api/zonas"), admin, "{\"nombre\":\"Terraza\"}")).andReturn(), "$.id");
        String url = "/uploads/" + r.getId() + "/planos/local-1234abcd.webp";
        String camarero = entrar(camareroId, "1234");
        mockMvc.perform(json(put("/api/zonas/" + zona + "/fondo"), camarero, "{\"url\":\"" + url + "\"}")).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/zonas/" + zona + "/fondo"), admin, "{\"url\":\"/uploads/1/planos/x.webp\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(put("/api/zonas/" + zona + "/fondo"), admin, "{\"url\":\"" + url + "\"}")).andExpect(status().isOk());
        mockMvc.perform(json(get("/api/zonas"), camarero, null)).andExpect(jsonPath("$[0].fondoUrl").value(url));
        mockMvc.perform(json(put("/api/zonas/" + zona + "/fondo"), admin, "{}")).andExpect(status().isOk()).andExpect(jsonPath("$.fondoUrl").isEmpty());
    }

    @Test
    void openApi_esPublico() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/auth/empleado']").exists());
    }
}
