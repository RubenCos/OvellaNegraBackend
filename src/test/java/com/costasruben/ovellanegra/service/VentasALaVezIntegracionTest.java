package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Varios TPV del mismo local a la vez, cada uno con su mesa: las raciones y el inventario cuadran igual. */
@SpringBootTest
@AutoConfigureMockMvc
class VentasALaVezIntegracionTest {

    private static final int TPV = 6;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private TenantRunner tenantRunner;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private PlatoRepository platos;
    @Autowired private InventarioRepository inventario;
    @Autowired private PlatoIngredienteRepository recetas;
    @Autowired private MesaRepository mesas;
    @Autowired private ComandaRepository comandas;
    @Autowired private LineaAnuladaRepository anuladas;

    private Restaurante r;
    private String token;
    private List<Long> mesaIds;
    private Long pulpo, codillo;

    @BeforeEach
    void preparar() {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        r = restaurantes.save(new Restaurante("Test", "test-av-" + sufijo, "AV" + sufijo, "x", true));
        token = jwtService.generarToken(r.getCodigo(), r.getId());
        mesaIds = en(() -> IntStream.rangeClosed(1, TPV).mapToObj(n -> mesas.save(Mesa.builder().numero(n).capacidad(4).build()).getId()).toList());
        pulpo = plato("Pulpo");
        codillo = plato("Codillo");
    }

    private Long plato(String nombre) {
        return en(() -> platos.save(Plato.builder().nombre(nombre).precio(BigDecimal.TEN).categoria(CategoriaPlato.SEGUNDO).build()).getId());
    }

    @AfterEach
    void limpiar() {
        en(() -> {
            anuladas.deleteAll();
            comandas.deleteAll();
            recetas.deleteAll();
            platos.deleteAll();
            inventario.deleteAll();
            mesas.deleteAll();
            return null;
        });
        restaurantes.deleteById(r.getId());
    }

    private <T> T en(Supplier<T> accion) {
        return tenantRunner.enTenant(r.getId(), accion);
    }

    private void raciones(Long plato, String cuantas) {
        en(() -> { platos.findById(plato).orElseThrow().setRacionesDisponibles(new BigDecimal(cuantas)); return null; });
    }

    private BigDecimal quedan(Long plato) {
        return en(() -> platos.findById(plato).orElseThrow().getRacionesDisponibles());
    }

    private MockHttpServletResponse pide(HttpMethod metodo, String ruta, String cuerpo) throws Exception {
        var b = request(metodo, ruta).header("Authorization", "Bearer " + token);
        return mockMvc.perform(cuerpo == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn().getResponse();
    }

    private MockHttpServletResponse pedir(int tpv, Long... pedidos) throws Exception {
        String lineas = Arrays.stream(pedidos).map(p -> "{\"platoId\":" + p + ",\"cantidad\":1}").reduce((a, b) -> a + "," + b).orElseThrow();
        return pide(HttpMethod.POST, "/api/comandas", "{\"mesaId\":" + mesaIds.get(tpv) + ",\"marcharTodo\":true,\"lineas\":[" + lineas + "]}");
    }

    private interface Accion { MockHttpServletResponse hacer(int tpv) throws Exception; }

    /** Todos salen en el mismo instante. Devuelve lo que contesta el servidor a cada uno, ordenado. */
    private List<Integer> aLaVez(Accion accion) throws Exception {
        try (var hilos = Executors.newFixedThreadPool(TPV)) {
            var salida = new CountDownLatch(1);
            List<Future<Integer>> respuestas = new ArrayList<>();
            for (int i = 0; i < TPV; i++) {
                int tpv = i;
                respuestas.add(hilos.submit(() -> { salida.await(); return accion.hacer(tpv).getStatus(); }));
            }
            salida.countDown();
            List<Integer> estados = new ArrayList<>();
            for (var f : respuestas) estados.add(f.get(30, TimeUnit.SECONDS));
            return estados.stream().sorted().toList();
        }
    }

    @RepeatedTest(5)
    void quedaUna_yLaPidenTodos_seVendeUnaSolaVez() throws Exception {
        raciones(pulpo, "1");
        assertThat(aLaVez(tpv -> pedir(tpv, pulpo))).containsExactly(201, 400, 400, 400, 400, 400);
        assertThat(quedan(pulpo)).isEqualByComparingTo("0");
    }

    /** Unos piden pulpo y codillo y otros al revés: ni se pierden raciones ni se quedan esperando el uno al otro. */
    @RepeatedTest(5)
    void dosPlatosEnOrdenDistinto_bajanLasQueSonYNadieFalla() throws Exception {
        raciones(pulpo, "20");
        raciones(codillo, "20");
        assertThat(aLaVez(tpv -> tpv % 2 == 0 ? pedir(tpv, pulpo, codillo) : pedir(tpv, codillo, pulpo))).containsOnly(201);
        assertThat(quedan(pulpo)).isEqualByComparingTo("14");
        assertThat(quedan(codillo)).isEqualByComparingTo("14");
    }

    @RepeatedTest(5)
    void anularYPedirALaVez_devuelveYDescuentaLoJusto() throws Exception {
        raciones(pulpo, "20");
        Map<Integer, String> anular = new HashMap<>();
        for (int tpv = 0; tpv < TPV; tpv += 2) {
            String c = pedir(tpv, pulpo, pulpo).getContentAsString();
            anular.put(tpv, "/api/comandas/" + JsonPath.read(c, "$.id") + "/lineas/" + JsonPath.read(c, "$.lineas[0].id") + "/anular");
        }
        assertThat(quedan(pulpo)).isEqualByComparingTo("14");
        // Tres anulan una y tres piden otra: se queda igual.
        assertThat(aLaVez(tpv -> tpv % 2 == 0 ? pide(HttpMethod.POST, anular.get(tpv), "{\"cantidad\":1,\"motivo\":\"Error\"}") : pedir(tpv, pulpo)))
                .allMatch(s -> s < 300);
        assertThat(quedan(pulpo)).isEqualByComparingTo("14");
    }

    @RepeatedTest(5)
    void despacharALaVezLoQueGastaLoMismo_descuentaTodo() throws Exception {
        en(() -> {
            Inventario patata = inventario.save(Inventario.builder().nombreIngrediente("Patata").unidad("kg").cantidad(new BigDecimal("10")).stockMinimo(BigDecimal.ONE).build());
            Inventario aceite = inventario.save(Inventario.builder().nombreIngrediente("Aceite").unidad("l").cantidad(new BigDecimal("10")).stockMinimo(BigDecimal.ONE).build());
            Plato p = platos.findById(pulpo).orElseThrow(), c = platos.findById(codillo).orElseThrow();
            for (Plato x : List.of(p, c)) for (Inventario i : x == p ? List.of(patata, aceite) : List.of(aceite, patata))
                recetas.save(PlatoIngrediente.builder().plato(x).ingrediente(i).cantidadUsada(new BigDecimal("0.500")).build());
            return null;
        });
        Map<Integer, String> comanda = new HashMap<>();
        for (int tpv = 0; tpv < TPV; tpv++)
            comanda.put(tpv, JsonPath.read(pedir(tpv, tpv % 2 == 0 ? pulpo : codillo).getContentAsString(), "$.id").toString());
        assertThat(aLaVez(tpv -> pide(HttpMethod.PATCH, "/api/comandas/" + comanda.get(tpv) + "/estado?estado=LISTA", null))).containsOnly(200);
        assertThat(en(() -> inventario.findAll())).allSatisfy(i -> assertThat(i.getCantidad()).isEqualByComparingTo("7"));
    }

    @Test
    void dosVecesLoMismoEnUnaOperacion_cuentanLasDos() throws Exception {
        raciones(pulpo, "10");
        List<String> lineas = new ArrayList<>();
        for (int tpv = 0; tpv < 2; tpv++) lineas.add(JsonPath.read(pedir(tpv, pulpo).getContentAsString(), "$.lineas[0].id").toString());
        assertThat(quedan(pulpo)).isEqualByComparingTo("8");
        String anular = lineas.stream().map(l -> "{\"lineaId\":" + l + ",\"accion\":\"ANULAR\",\"cantidad\":1,\"motivo\":\"Error\"}").reduce((a, b) -> a + "," + b).orElseThrow();
        assertThat(pide(HttpMethod.POST, "/api/comandas/avances", "{\"cambios\":[" + anular + "]}").getStatus()).isEqualTo(200);
        assertThat(quedan(pulpo)).isEqualByComparingTo("10");

        Long patata = en(() -> inventario.save(Inventario.builder().nombreIngrediente("Patata").unidad("kg").cantidad(BigDecimal.ONE).stockMinimo(BigDecimal.ONE).build()).getId());
        assertThat(pide(HttpMethod.POST, "/api/inventario/entradas", "{\"lineas\":[{\"id\":" + patata + ",\"cantidad\":2},{\"id\":" + patata + ",\"cantidad\":3}]}").getStatus()).isEqualTo(200);
        assertThat(en(() -> inventario.findById(patata).orElseThrow().getCantidad())).isEqualByComparingTo("6");
    }
}
