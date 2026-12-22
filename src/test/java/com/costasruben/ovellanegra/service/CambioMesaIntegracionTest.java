package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.*;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Mover y juntar mesas, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class CambioMesaIntegracionTest {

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
    @Autowired private PedidoMesaRepository pedidos;
    @Autowired private RegistroFacturacionRepository registros;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;
    @Autowired private SerieTicketRepository series;

    private Restaurante r;
    private String admin, camarero;
    private Long cinco, ocho, codillo, caldo;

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
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), ruta);
    }

    private static long id(ResultActions r, String ruta) throws Exception { return ((Number) lee(r, ruta)).longValue(); }

    private Long mesa(int numero) {
        return enRestaurante(() -> mesas.save(Mesa.builder().numero(numero).capacidad(4).build()).getId());
    }

    private Long plato(String nombre, String precio, CategoriaPlato categoria) {
        return enRestaurante(() -> platos.save(Plato.builder().nombre(nombre).precio(new BigDecimal(precio)).categoria(categoria)
                .responsable(Responsable.COCINA).build()).getId());
    }

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        Restaurante nuevo = new Restaurante("Test", "test-cm-" + sufijo, "CM" + sufijo, passwordEncoder.encode("9999"), false);
        nuevo.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        r = restaurantes.save(nuevo);
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        cinco = mesa(5);
        ocho = mesa(8);
        codillo = plato("Codillo", "16.00", CategoriaPlato.SEGUNDO);
        caldo = plato("Caldo", "6.50", CategoriaPlato.PRIMERO);
        String dispositivo = lee(pide(post("/api/auth/dispositivo"), null,
                "{'codigo':'" + r.getCodigo() + "','pin':'9999','nombre':'Barra','tipo':'TPV'}"), "$.token");
        long ana = id(pide(post("/api/empleados"), admin, "{'nombre':'Ana','rol':'CAMARERO','pin':'1234'}"), "$.id");
        camarero = lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + ana + ",'pin':'1234'}"), "$.token");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            registros.deleteAll();
            pedidos.deleteAll();
            pagoLineas.deleteAll();
            tickets.deleteAll();
            comandas.deleteAll();
            mesas.deleteAll();
            platos.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.delete(r);
    }

    private ResultActions pedir(Long mesa, String... lineas) throws Exception {
        return pide(post("/api/comandas"), camarero, "{'mesaId':" + mesa + ",'lineas':[" + String.join(",", lineas) + "]}").andExpect(status().isCreated());
    }

    private static String linea(Long plato, int cantidad) { return "{'platoId':" + plato + ",'cantidad':" + cantidad + "}"; }

    private ResultActions mover(Long origen, Long destino, boolean juntar) throws Exception {
        return pide(post("/api/mesas/" + origen + "/mover"), camarero, "{'destinoId':" + destino + ",'juntar':" + juntar + "}");
    }

    private ResultActions cuenta(int mesa) throws Exception { return pide(post("/api/cobro/ticket/" + mesa), camarero, null); }

    private ResultActions pagar(int mesa, String importe) throws Exception {
        return pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':" + mesa + ",'metodoPago':'EFECTIVO','importe':" + importe + "}");
    }

    private EstadoMesa estado(Long mesa) { return enRestaurante(() -> mesas.findById(mesa).orElseThrow().getEstado()); }

    private long cuentasSinCobrar() { return enRestaurante(() -> tickets.findAll().stream().filter(t -> !t.getPagado()).count()); }

    @Test
    void aUnaMesaLibre_vaTodo_conLoEmpezadoYLoPagado_ySeCobraAlli() throws Exception {
        ResultActions c = pedir(cinco, linea(caldo, 2), linea(codillo, 1));
        long comanda = id(c, "$.id"), lineaCaldo = id(c, "$.lineas[0].id");
        pide(post("/api/comandas/" + comanda + "/lineas/estado"), camarero, "{'lineaIds':[" + lineaCaldo + "],'estado':'EN_PREPARACION'}").andExpect(status().isOk());
        cuenta(5).andExpect(jsonPath("$.totalConIva").value(29.0));
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':5,'metodoPago':'EFECTIVO','importe':6.5,'lineas':[{'lineaId':" + lineaCaldo + ",'cantidad':1}]}")
                .andExpect(jsonPath("$.pagado").value(false));

        mover(cinco, ocho, false).andExpect(status().isOk()).andExpect(jsonPath("$.numero").value(8)).andExpect(jsonPath("$.estado").value("ESPERANDO_COBRO"));

        assertThat(estado(cinco)).isEqualTo(EstadoMesa.LIBRE);
        pide(get("/api/comandas/mesa/" + cinco), camarero, null).andExpect(jsonPath("$.length()").value(0));
        pide(get("/api/comandas/mesa/" + ocho), camarero, null).andExpect(jsonPath("$[0].id").value(comanda)).andExpect(jsonPath("$[0].mesaNumero").value(8))
                .andExpect(jsonPath("$[0].lineas[0].estado").value("EN_PREPARACION")).andExpect(jsonPath("$[0].lineas[1].retenida").value(true));
        pagar(5, "22.5").andExpect(status().isBadRequest());
        cuenta(8).andExpect(jsonPath("$.pendiente").value(22.5)).andExpect(jsonPath("$.lineas[0].cantidadCobrada").value(1));
        pagar(8, "22.5").andExpect(jsonPath("$.pagado").value(true)).andExpect(jsonPath("$.numeroCompleto").value("TPV1-000001"));

        assertThat(estado(ocho)).isEqualTo(EstadoMesa.LIBRE);
        pide(get("/api/caja/hoy"), admin, null).andExpect(jsonPath("$.totalEfectivo").value(29.0)).andExpect(jsonPath("$.mesasAbiertas.length()").value(0));
        assertThat(enRestaurante(() -> registros.findAll().size())).isEqualTo(1);
        // La mesa de antes vuelve a empezar de cero.
        pedir(cinco, linea(caldo, 1));
        cuenta(5).andExpect(jsonPath("$.pendiente").value(6.5));
    }

    @Test
    void aUnaMesaOcupada_soloSiSePideJuntar_yQuedaUnaCuentaConLasDos() throws Exception {
        pedir(cinco, linea(caldo, 1), linea(codillo, 1));
        pedir(ocho, linea(caldo, 2), linea(codillo, 1));
        mover(cinco, ocho, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("ocupada")));
        assertThat(estado(cinco)).isEqualTo(EstadoMesa.OCUPADA);

        mover(cinco, ocho, true).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OCUPADA"));
        ResultActions juntas = pide(get("/api/comandas/mesa/" + ocho), camarero, null).andExpect(jsonPath("$.length()").value(2));
        // Una ronda más de segundos espera con los de las dos comandas.
        pedir(ocho, linea(codillo, 1)).andExpect(jsonPath("$.lineas[?(@.platoNombre=='Codillo' && @.retenida==false)]").isEmpty());
        for (int i = 0; i < 2; i++)
            pide(post("/api/comandas/" + id(juntas, "$[" + i + "].id") + "/marchar?curso=SEGUNDO"), camarero, null).andExpect(status().isOk());

        cuenta(8).andExpect(jsonPath("$.totalConIva").value(67.5)).andExpect(jsonPath("$.lineas.length()").value(5));
        pagar(8, "67.5").andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void conLasDosCuentasSacadas_quedaLaQueTieneCobros() throws Exception {
        // Los cobros están en la que se mueve.
        pedir(cinco, linea(caldo, 1));
        cuenta(5);
        pagar(5, "2");
        pedir(ocho, linea(codillo, 1));
        cuenta(8);
        mover(cinco, ocho, true).andExpect(jsonPath("$.estado").value("ESPERANDO_COBRO"));
        assertThat(cuentasSinCobrar()).isEqualTo(1);
        cuenta(8).andExpect(jsonPath("$.totalConIva").value(22.5)).andExpect(jsonPath("$.pagadoHastaAhora").value(2.0));

        // Y ahora en la de destino.
        pedir(cinco, linea(caldo, 1));
        cuenta(5);
        mover(cinco, ocho, true).andExpect(status().isOk());
        assertThat(cuentasSinCobrar()).isEqualTo(1);
        cuenta(8).andExpect(jsonPath("$.pendiente").value(27.0));

        // Con cobros en las dos no se sabe cuál dejar: ni se mueve nada.
        pedir(cinco, linea(caldo, 1));
        cuenta(5);
        pagar(5, "1");
        mover(cinco, ocho, true).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("cobros a medias")));
        cuenta(5).andExpect(jsonPath("$.pendiente").value(5.5));
        cuenta(8).andExpect(jsonPath("$.pendiente").value(27.0));
        pagar(8, "27").andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/caja/hoy"), admin, null).andExpect(jsonPath("$.totalEfectivo").value(30.0));
    }

    @Test
    void loQueNoSePuedeMover() throws Exception {
        mover(cinco, ocho, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("nada que mover")));
        pedir(cinco, linea(caldo, 1));
        mover(cinco, cinco, true).andExpect(status().isBadRequest());
        mover(cinco, 999_999_999L, false).andExpect(status().isNotFound());
        pide(post("/api/mesas/" + cinco + "/mover"), null, "{'destinoId':" + ocho + "}").andExpect(status().isUnauthorized());
        long barra = id(pide(post("/api/mesas/barra"), camarero, null), "$.id");
        mover(cinco, barra, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("venta rápida")));

        // Un pedido del móvil sin atender: al aceptarlo iría a la mesa que ya no es la suya.
        pide(patch("/api/config/pedidos"), admin, "{'activo':true}").andExpect(status().isOk());
        String codigo = enRestaurante(() -> mesas.findById(cinco).orElseThrow().getCodigoQr());
        pide(post("/api/public/" + r.getSlug() + "/mesa/" + codigo + "/pedidos"), null, "{'lineas':[" + linea(caldo, 1) + "]}").andExpect(status().isCreated());
        mover(cinco, ocho, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("sin atender")));
        long pedido = id(pide(get("/api/pedidos"), camarero, null), "$[0].id");
        pide(post("/api/pedidos/" + pedido + "/aceptar"), camarero, "{}").andExpect(status().isOk());
        mover(cinco, ocho, false).andExpect(status().isOk());
        cuenta(8).andExpect(jsonPath("$.totalConIva").value(13.0));
    }

    @Test
    void otroRestaurante_niVeNiMueveEstasMesas() throws Exception {
        pedir(cinco, linea(caldo, 1));
        String s = UUID.randomUUID().toString().substring(0, 8);
        Restaurante otro = restaurantes.save(new Restaurante("Otro", "test-cm2-" + s, "CN" + s, passwordEncoder.encode("9999"), false));
        try {
            pide(post("/api/mesas/" + cinco + "/mover"), jwtService.generarToken(otro.getCodigo(), otro.getId()), "{'destinoId':" + ocho + "}")
                    .andExpect(status().isNotFound());
            assertThat(estado(cinco)).isEqualTo(EstadoMesa.OCUPADA);
        } finally {
            restaurantes.delete(otro);
        }
    }

    @Test
    void dosCambiosCruzadosALaVez_noSeBloqueanNiPierdenNada() throws Exception {
        pedir(cinco, linea(caldo, 1));
        pedir(ocho, linea(codillo, 1));
        try (var hilos = Executors.newFixedThreadPool(2)) {
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Integer>> respuestas = new ArrayList<>();
            for (Long[] par : List.of(new Long[]{cinco, ocho}, new Long[]{ocho, cinco})) respuestas.add(hilos.submit(() -> {
                salida.await();
                return mover(par[0], par[1], true).andReturn().getResponse().getStatus();
            }));
            salida.countDown();
            // El segundo mueve las dos comandas de vuelta: van juntas, acaben donde acaben.
            for (var f : respuestas) assertThat(f.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        }
        List<Integer> porMesa = enRestaurante(() -> List.of(comandas.findComandasActivasPorMesa(cinco).size(), comandas.findComandasActivasPorMesa(ocho).size()));
        assertThat(porMesa).containsExactlyInAnyOrder(0, 2);
        assertThat(List.of(estado(cinco), estado(ocho))).containsExactlyInAnyOrder(EstadoMesa.LIBRE, EstadoMesa.OCUPADA);
    }
}
