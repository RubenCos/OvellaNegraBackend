package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.Responsable;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Pedir desde el móvil en la mesa y venta rápida de barra, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class PedidosYBarraIntegracionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private MesaRepository mesas;
    @Autowired private PlatoRepository platos;
    @Autowired private ComandaRepository comandas;
    @Autowired private TicketRepository tickets;
    @Autowired private PagoLineaRepository pagoLineas;
    @Autowired private LineaAnuladaRepository anuladas;
    @Autowired private PedidoMesaRepository pedidos;
    @Autowired private OperacionIdempotenteRepository operaciones;
    @Autowired private ZonaRepository zonas;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;
    @Autowired private SerieTicketRepository series;

    private Restaurante r;
    private String admin, camarero;
    private Long mesaId, codillo, caldo, tarta, cana;

    private <T> T enRestaurante(Supplier<T> accion) {
        TenantContext.set(r.getId());
        try {
            return tx.execute(st -> accion.get());
        } finally {
            TenantContext.clear();
        }
    }

    private ResultActions pide(MockHttpServletRequestBuilder b, String token, String cuerpo) throws Exception {
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(cuerpo == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(cuerpo.replace('\'', '"')));
    }

    private static <T> T lee(ResultActions r, String ruta) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8), ruta);
    }

    private static long id(ResultActions r, String ruta) throws Exception {
        return ((Number) lee(r, ruta)).longValue();
    }

    private Long plato(String nombre, String precio, CategoriaPlato categoria) {
        return enRestaurante(() -> platos.save(Plato.builder().nombre(nombre).precio(new BigDecimal(precio)).categoria(categoria)
                .responsable(categoria == CategoriaPlato.BEBIDA ? Responsable.BARRA : Responsable.COCINA).build()).getId());
    }

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        r = restaurantes.save(new Restaurante("Test", "test-pb-" + sufijo, "PB" + sufijo, passwordEncoder.encode("9999"), false));
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        mesaId = enRestaurante(() -> mesas.save(Mesa.builder().numero(1).capacidad(4).build()).getId());
        codillo = plato("Codillo", "16.00", CategoriaPlato.SEGUNDO);
        caldo = plato("Caldo", "6.50", CategoriaPlato.PRIMERO);
        tarta = plato("Tarta", "5.50", CategoriaPlato.POSTRE);
        cana = plato("Caña", "2.20", CategoriaPlato.BEBIDA);
        String dispositivo = lee(pide(post("/api/auth/dispositivo"), null,
                "{'codigo':'" + r.getCodigo() + "','pin':'9999','nombre':'Barra','tipo':'TPV'}"), "$.token");
        long ana = id(pide(post("/api/empleados"), admin, "{'nombre':'Ana','rol':'CAMARERO','pin':'1234'}"), "$.id");
        camarero = lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + ana + ",'pin':'1234'}"), "$.token");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            pedidos.deleteAll();
            pagoLineas.deleteAll();
            tickets.deleteAll();
            anuladas.deleteAll();
            comandas.deleteAll();
            mesas.deleteAll();
            platos.deleteAll();
            operaciones.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.delete(r);
    }

    private String url(String resto) { return "/api/public/" + r.getSlug() + resto; }

    private String codigo() { return enRestaurante(() -> mesas.findById(mesaId).orElseThrow().getCodigoQr()); }

    private void activarPedidos() throws Exception {
        pide(patch("/api/config/pedidos"), admin, "{'activo':true}").andExpect(status().isOk());
    }

    private String linea(Long plato, int cantidad) { return "{'platoId':" + plato + ",'cantidad':" + cantidad + "}"; }

    private ResultActions pideCliente(String lineas) throws Exception {
        return pide(post(url("/mesa/" + codigo() + "/pedidos")), null, "{'lineas':[" + lineas + "]}");
    }

    @Test
    void elPedidoDelMovil_noLlegaACocinaHastaQueUnCamareroLoAcepta_ySeCobraEnLaCuentaDeLaMesa() throws Exception {
        pide(get(url("/mesa/" + codigo())), null, null).andExpect(jsonPath("$.numero").value(1)).andExpect(jsonPath("$.pedidos").value(false));
        pideCliente(linea(codillo, 1)).andExpect(status().isBadRequest()); // el dueño aún no lo ha activado
        pide(patch("/api/config/pedidos"), camarero, "{'activo':true}").andExpect(status().isForbidden());
        activarPedidos();

        ResultActions pedido = pideCliente(linea(codillo, 2) + "," + linea(tarta, 1) + "," + linea(cana, 1)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.total").value(39.7)).andExpect(jsonPath("$.id").isEmpty());
        String clave = lee(pedido, "$.clave");
        assertThat(enRestaurante(() -> comandas.findAll())).isEmpty();
        assertThat(enRestaurante(() -> mesas.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);

        pide(get("/api/pedidos"), null, null).andExpect(status().isUnauthorized());
        ResultActions lista = pide(get("/api/pedidos"), camarero, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].mesaNumero").value(1)).andExpect(jsonPath("$[0].clave").isEmpty());
        long id = id(lista, "$[0].id");
        // El camarero quita la tarta y lo acepta: el cliente ve lo que ha ido a cocina.
        pide(post("/api/pedidos/" + id + "/aceptar"), camarero, "{'quitar':[1]}").andExpect(status().isOk());
        pide(get(url("/pedidos/" + clave)), null, null).andExpect(jsonPath("$.estado").value("ACEPTADO"))
                .andExpect(jsonPath("$.lineas.length()").value(2)).andExpect(jsonPath("$.total").value(34.2));
        pide(post("/api/pedidos/" + id + "/aceptar"), camarero, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Este pedido ya lo ha atendido Ana."));
        pide(get("/api/pedidos"), camarero, null).andExpect(jsonPath("$.length()").value(0));

        // Y se cobra en el TPV, con lo demás de la mesa.
        pide(post("/api/comandas"), camarero, "{'mesaId':" + mesaId + ",'lineas':[" + linea(caldo, 1) + "]}").andExpect(status().isCreated());
        pide(post("/api/cobro/ticket/1"), camarero, null).andExpect(jsonPath("$.totalConIva").value(40.7));
    }

    @Test
    void rechazar_agotarseMientrasTanto_yCaducar() throws Exception {
        activarPedidos();
        ResultActions uno = pideCliente(linea(caldo, 1));
        long id = id(pide(get("/api/pedidos"), camarero, null), "$[0].id");
        pide(post("/api/pedidos/" + id + "/rechazar"), camarero, "{'motivo':'La cocina ya ha cerrado'}").andExpect(status().isOk());
        pide(get(url("/pedidos/" + lee(uno, "$.clave"))), null, null).andExpect(jsonPath("$.estado").value("RECHAZADO"))
                .andExpect(jsonPath("$.motivo").value("La cocina ya ha cerrado"));

        pideCliente(linea(codillo, 2) + "," + linea(caldo, 1)).andExpect(status().isCreated());
        long dos = id(pide(get("/api/pedidos"), camarero, null), "$[0].id");
        enRestaurante(() -> { platos.findById(codillo).orElseThrow().setRacionesDisponibles(new BigDecimal("1")); return null; });
        pide(post("/api/pedidos/" + dos + "/aceptar"), camarero, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("De 'Codillo' solo quedan 1 raciones."));
        assertThat(enRestaurante(() -> comandas.findAll())).isEmpty();
        pide(post("/api/pedidos/" + dos + "/aceptar"), camarero, "{'quitar':[0,1]}").andExpect(status().isBadRequest());
        pide(post("/api/pedidos/" + dos + "/aceptar"), camarero, "{'quitar':[0]}").andExpect(status().isOk());

        ResultActions tres = pideCliente(linea(caldo, 1));
        long id3 = id(pide(get("/api/pedidos"), camarero, null), "$[0].id");
        enRestaurante(() -> { org.springframework.test.util.ReflectionTestUtils.setField(pedidos.findById(id3).orElseThrow(), "fecha",
                java.time.LocalDateTime.now().minusHours(1)); return null; });
        pide(get(url("/pedidos/" + lee(tres, "$.clave"))), null, null).andExpect(jsonPath("$.estado").value("CADUCADO"));
        pide(get("/api/pedidos"), camarero, null).andExpect(jsonPath("$.length()").value(0));
        pide(post("/api/pedidos/" + id3 + "/aceptar"), camarero, "{}").andExpect(status().isBadRequest());
    }

    @Test
    void loQueUnMovilNoPuedeHacer() throws Exception {
        activarPedidos();
        pide(post(url("/mesa/inventado1234/pedidos")), null, "{'lineas':[" + linea(caldo, 1) + "]}").andExpect(status().isNotFound());
        pideCliente(linea(caldo, 51)).andExpect(status().isBadRequest());
        pideCliente("{'platoId':999999999,'cantidad':1}").andExpect(status().isNotFound());
        enRestaurante(() -> { platos.findById(tarta).orElseThrow().setDisponible(false); return null; });
        pideCliente(linea(tarta, 1)).andExpect(status().isBadRequest());
        pide(get(url("/pedidos/" + UUID.randomUUID())), null, null).andExpect(status().isNotFound());

        for (int i = 0; i < 3; i++) pideCliente(linea(caldo, 1)).andExpect(status().isCreated());
        pideCliente(linea(caldo, 1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("3 pedidos")));
        // Con el código cambiado, el QR de antes ya no pide.
        String viejo = codigo();
        pide(post("/api/mesas/" + mesaId + "/qr"), admin, null).andExpect(status().isOk());
        pide(get(url("/mesa/" + viejo)), null, null).andExpect(status().isNotFound());
    }

    @Test
    void dosCamarerosAceptanALaVez_unaSolaComanda() throws Exception {
        activarPedidos();
        pideCliente(linea(caldo, 1));
        long id = id(pide(get("/api/pedidos"), camarero, null), "$[0].id");
        try (var hilos = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var salida = new java.util.concurrent.CountDownLatch(1);
            List<java.util.concurrent.Future<Integer>> respuestas = new java.util.ArrayList<>();
            for (int i = 0; i < 2; i++) respuestas.add(hilos.submit(() -> {
                salida.await();
                return pide(post("/api/pedidos/" + id + "/aceptar"), camarero, "{}").andReturn().getResponse().getStatus();
            }));
            salida.countDown();
            List<Integer> estados = new java.util.ArrayList<>();
            for (var f : respuestas) estados.add(f.get(30, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(estados).containsExactlyInAnyOrder(200, 400);
        }
        assertThat(enRestaurante(() -> comandas.findComandasActivasPorMesa(mesaId).getFirst().getLineas().size())).isEqualTo(1);
    }

    private long barra() throws Exception {
        return id(pide(post("/api/mesas/barra"), camarero, null).andExpect(status().isOk()).andExpect(jsonPath("$.numero").value(9001)), "$.id");
    }

    @Test
    void elMismoTpvPideSuBarraVariasVecesALaVez_unaSolaMesa() throws Exception {
        try (var hilos = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var salida = new java.util.concurrent.CountDownLatch(1);
            List<java.util.concurrent.Future<Long>> respuestas = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) respuestas.add(hilos.submit(() -> { salida.await(); return barra(); }));
            salida.countDown();
            java.util.Set<Long> ids = new java.util.HashSet<>();
            for (var f : respuestas) ids.add(f.get(30, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
        }
    }

    @Test
    void ventaRapida_loDeBarraSale_yLoDeCocinaSigueEnSuPantallaHastaRecogerlo() throws Exception {
        long barra = barra();
        assertThat(barra()).isEqualTo(barra);
        // En la barra no se marcha nada: la tarta sale con lo demás.
        pide(post("/api/comandas"), camarero, "{'mesaId':" + barra + ",'lineas':[" + linea(cana, 2) + "," + linea(caldo, 1) + "," + linea(tarta, 1) + "]}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.lineas[?(@.retenida==true)]").isEmpty());
        pide(post("/api/cobro/ticket/9001"), camarero, null).andExpect(jsonPath("$.totalConIva").value(16.4));
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':9001,'metodoPago':'EFECTIVO','importe':16.4}").andExpect(jsonPath("$.pagado").value(true));

        ResultActions cocina = pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].pagada").value(true)).andExpect(jsonPath("$[0].porRecoger").value(true))
                .andExpect(jsonPath("$[0].lineas[?(@.platoNombre=='Caña')].entregada").value(true))
                .andExpect(jsonPath("$[0].lineas[?(@.platoNombre=='Caldo')].estado").value("PENDIENTE"));
        // La siguiente venta empieza de cero.
        pide(get("/api/comandas/mesa/" + barra), camarero, null).andExpect(jsonPath("$.length()").value(0));

        long comanda = id(cocina, "$[0].id");
        List<Integer> deCocina = lee(cocina, "$[0].lineas[?(@.responsable=='COCINA')].id");
        pide(post("/api/comandas/" + comanda + "/lineas/estado"), camarero, "{'lineaIds':" + deCocina + ",'estado':'LISTA'}").andExpect(status().isOk());
        pide(patch("/api/comandas/" + comanda + "/entregar?responsable=COCINA"), camarero, null).andExpect(jsonPath("$.porRecoger").value(false));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void ventaRapida_soloDeBarra_oSinConexion_noDejaNadaEnCocina() throws Exception {
        long barra = barra();
        pide(post("/api/comandas"), camarero, "{'mesaId':" + barra + ",'lineas':[" + linea(cana, 1) + "]}");
        pide(post("/api/cobro/ticket/9001"), camarero, null);
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':9001,'metodoPago':'EFECTIVO','importe':2.2}").andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(0));

        String hora = java.time.LocalDateTime.now().minusMinutes(20).withNano(0).toString();
        pide(post("/api/comandas"), camarero, "{'mesaId':" + barra + ",'creadaSinConexion':true,'fechaHoraCliente':'" + hora + "','lineas':[" + linea(caldo, 1) + "]}");
        pide(post("/api/cobro/ticket/9001"), camarero, null);
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':9001,'metodoPago':'EFECTIVO','importe':6.5,'fechaHoraCliente':'" + hora + "'}")
                .andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(0));

        // No sale en los QR ni se puede poner a mano en el plano.
        pide(get("/api/mesas/qr"), admin, null).andExpect(jsonPath("$.length()").value(1));
        long zona = id(pide(post("/api/zonas"), admin, "{'nombre':'Terraza'}"), "$.id");
        pide(put("/api/zonas/" + zona + "/mesas"), admin, "[{'numero':9001,'capacidad':2,'posX':10,'posY':10}]").andExpect(status().isBadRequest());
        enRestaurante(() -> { zonas.deleteAll(); return null; });
    }
}
