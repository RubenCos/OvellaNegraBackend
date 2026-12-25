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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Varios restaurantes que cobran en el mismo instante no se estorban, tampoco al estrenar su serie y su cadena de Verifactu. */
@SpringBootTest
@AutoConfigureMockMvc
class PrimerCobroALaVezIntegracionTest {

    private static final int LOCALES = 6;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private TenantRunner tenantRunner;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private PlatoRepository platos;
    @Autowired private MesaRepository mesas;
    @Autowired private ComandaRepository comandas;
    @Autowired private TicketRepository tickets;
    @Autowired private PagoLineaRepository pagoLineas;
    @Autowired private RegistroFacturacionRepository registros;
    @Autowired private SerieTicketRepository series;

    private record Local(Restaurante r, String token, Long mesa, Long plato) {}
    private final List<Local> locales = new ArrayList<>();

    @BeforeEach
    void preparar() {
        for (int i = 0; i < LOCALES; i++) {
            String sufijo = UUID.randomUUID().toString().substring(0, 8);
            Restaurante nuevo = new Restaurante("Test", "test-pc-" + sufijo, "PC" + sufijo, "x", true);
            nuevo.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
            Restaurante r = restaurantes.save(nuevo);
            locales.add(tenantRunner.enTenant(r.getId(), () -> new Local(r, jwtService.generarToken(r.getCodigo(), r.getId()),
                    mesas.save(Mesa.builder().numero(1).capacidad(4).build()).getId(),
                    platos.save(Plato.builder().nombre("Caldo").precio(BigDecimal.TEN).categoria(CategoriaPlato.PRIMERO).build()).getId())));
        }
    }

    @AfterEach
    void limpiar() {
        for (Local l : locales) {
            tenantRunner.enTenant(l.r().getId(), () -> {
                registros.deleteAll();
                pagoLineas.deleteAll();
                tickets.deleteAll();
                comandas.deleteAll();
                platos.deleteAll();
                mesas.deleteAll();
                series.deleteAll();
                return null;
            });
            restaurantes.deleteById(l.r().getId());
        }
    }

    private MockHttpServletResponse pide(Local l, String ruta, String cuerpo) throws Exception {
        var b = request(HttpMethod.POST, ruta).header("Authorization", "Bearer " + l.token());
        return mockMvc.perform(cuerpo == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn().getResponse();
    }

    /** Cada local tiene una mesa por cobrar y todos la cobran a la vez. Devuelve el número de cada factura, o el error. */
    private List<String> cobranTodos() throws Exception {
        for (Local l : locales) {
            assertThat(pide(l, "/api/comandas", "{\"mesaId\":" + l.mesa() + ",\"lineas\":[{\"platoId\":" + l.plato() + ",\"cantidad\":1}]}").getStatus()).isEqualTo(201);
            assertThat(pide(l, "/api/cobro/ticket/1", null).getStatus()).isEqualTo(200);
        }
        try (var hilos = Executors.newFixedThreadPool(LOCALES)) {
            var salida = new CountDownLatch(1);
            List<Future<String>> respuestas = new ArrayList<>();
            for (Local l : locales) respuestas.add(hilos.submit(() -> {
                salida.await();
                var r = pide(l, "/api/cobro/pagar", "{\"mesaNumero\":1,\"metodoPago\":\"TARJETA\",\"importe\":10}");
                return r.getStatus() == 200 ? JsonPath.read(r.getContentAsString(), "$.numeroCompleto") : r.getStatus() + " " + r.getContentAsString();
            }));
            salida.countDown();
            List<String> numeros = new ArrayList<>();
            for (var f : respuestas) numeros.add(f.get(30, TimeUnit.SECONDS));
            return numeros;
        }
    }

    @RepeatedTest(5)
    void todosCobranYCadaUnoLlevaSuCuenta() throws Exception {
        assertThat(cobranTodos()).hasSize(LOCALES).containsOnly("WEB-000001");
        assertThat(cobranTodos()).hasSize(LOCALES).containsOnly("WEB-000002");
        for (Local l : locales)
            assertThat(tenantRunner.enTenant(l.r().getId(), () -> registros.count())).isEqualTo(2);
    }
}
