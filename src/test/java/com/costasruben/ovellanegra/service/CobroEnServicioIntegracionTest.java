package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.*;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Lo que falló en el servicio de prueba: un cobro repetido tras un corte, la mesa fantasma y cobrar con platos por salir. */
@SpringBootTest
@AutoConfigureMockMvc
class CobroEnServicioIntegracionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TenantRunner tenantRunner;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private PlatoRepository platos;
    @Autowired private InventarioRepository inventario;
    @Autowired private PlatoIngredienteRepository recetas;
    @Autowired private MesaRepository mesas;
    @Autowired private ComandaRepository comandas;
    @Autowired private TicketRepository tickets;
    @Autowired private PagoLineaRepository pagoLineas;
    @Autowired private RegistroFacturacionRepository registros;
    @Autowired private SerieTicketRepository series;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;

    private Restaurante r;
    private String admin, encargada, camarero;
    private Long mesa, caldo, codillo, vino;

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        Restaurante nuevo = new Restaurante("Test", "test-cs-" + sufijo, "CS" + sufijo, passwordEncoder.encode("9999"), true);
        nuevo.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        r = restaurantes.save(nuevo);
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        mesa = en(() -> mesas.save(Mesa.builder().numero(2).capacidad(4).build()).getId());
        caldo = plato("Caldo", "6.00", CategoriaPlato.PRIMERO, Responsable.COCINA);
        codillo = plato("Codillo", "16.00", CategoriaPlato.SEGUNDO, Responsable.COCINA);
        vino = plato("Vino", "14.00", CategoriaPlato.BEBIDA, Responsable.BARRA);
        en(() -> {
            Inventario i = inventario.save(Inventario.builder().nombreIngrediente("Codillos").unidad("ud").cantidad(new BigDecimal("40")).stockMinimo(BigDecimal.ONE).build());
            return recetas.save(PlatoIngrediente.builder().plato(platos.findById(codillo).orElseThrow()).ingrediente(i).cantidadUsada(BigDecimal.ONE).build());
        });
        String tpv = equipo("TPV");
        encargada = empleado(tpv, "Uxía", "ENCARGADO");
        camarero = empleado(tpv, "Brais", "CAMARERO");
    }

    private Long plato(String nombre, String precio, CategoriaPlato c, Responsable quien) {
        return en(() -> platos.save(Plato.builder().nombre(nombre).precio(new BigDecimal(precio)).categoria(c).responsable(quien).build()).getId());
    }

    private String equipo(String tipo) throws Exception {
        return JsonPath.read(pide(HttpMethod.POST, "/api/auth/dispositivo", null, "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"9999\",\"nombre\":\"" + tipo + "\",\"tipo\":\"" + tipo + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.token");
    }

    private String empleado(String dispositivo, String nombre, String rol) throws Exception {
        Object id = JsonPath.read(pide(HttpMethod.POST, "/api/empleados", admin, "{\"nombre\":\"" + nombre + "\",\"rol\":\"" + rol + "\",\"pin\":\"1357\"}").andReturn().getResponse().getContentAsString(), "$.id");
        return JsonPath.read(pide(HttpMethod.POST, "/api/auth/empleado", dispositivo, "{\"empleadoId\":" + id + ",\"pin\":\"1357\"}").andReturn().getResponse().getContentAsString(), "$.token");
    }

    @AfterEach
    void limpiar() {
        en(() -> {
            registros.deleteAll();
            pagoLineas.deleteAll();
            tickets.deleteAll();
            comandas.deleteAll();
            recetas.deleteAll();
            platos.deleteAll();
            inventario.deleteAll();
            mesas.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.deleteById(r.getId());
    }

    private <T> T en(Supplier<T> accion) {
        return tenantRunner.enTenant(r.getId(), accion);
    }

    private ResultActions pide(HttpMethod metodo, String ruta, String token, String cuerpo) throws Exception {
        var b = request(metodo, ruta);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
        return mockMvc.perform(b);
    }

    private void pedir(Long... pedidos) throws Exception {
        String lineas = java.util.Arrays.stream(pedidos).map(p -> "{\"platoId\":" + p + ",\"cantidad\":1}").reduce((a, b) -> a + "," + b).orElseThrow();
        pide(HttpMethod.POST, "/api/comandas", camarero, "{\"mesaId\":" + mesa + ",\"lineas\":[" + lineas + "]}").andExpect(status().isCreated());
    }

    private ResultActions cuenta() throws Exception {
        return pide(HttpMethod.POST, "/api/cobro/ticket/2", encargada, null).andExpect(status().isOk());
    }

    private void cobrar(String importe, String mas) throws Exception {
        cuenta();
        pide(HttpMethod.POST, "/api/cobro/pagar", encargada, "{\"mesaNumero\":2,\"metodoPago\":\"TARJETA\",\"importe\":" + importe + mas + "}").andExpect(status().isOk()).andExpect(jsonPath("$.pagado").value(true));
    }

    private BigDecimal codillos() {
        return en(() -> inventario.findAll().getFirst().getCantidad());
    }

    private EstadoMesa estado() {
        return en(() -> mesas.findById(mesa).orElseThrow().getEstado());
    }

    /** Como la pantalla de cocina: línea a línea. */
    private void despachar(Object comanda) throws Exception {
        Object ids = JsonPath.read(pide(HttpMethod.GET, "/api/comandas/" + comanda, encargada, null).andReturn().getResponse().getContentAsString(), "$.lineas[*].id");
        pide(HttpMethod.POST, "/api/comandas/" + comanda + "/lineas/estado", encargada, "{\"lineaIds\":" + ids + ",\"estado\":\"LISTA\"}").andExpect(status().isOk());
    }

    // ── Cobrada dos veces ───────────────────────────────────────

    @Test
    void laFacturaRepetida_quedaRegistradaYAnulada_yLaCajaNoCambia() throws Exception {
        pedir(caldo);
        cobrar("6.00", "");
        LocalDateTime cobrada = LocalDateTime.now().minusMinutes(5).withNano(0);
        String repetido = "{\"mesaNumero\":2,\"importe\":6.00,\"metodoPago\":\"EFECTIVO\",\"numeroTicket\":8,\"fechaHoraCliente\":\"" + cobrada + "\"}";
        pide(HttpMethod.POST, "/api/cobro/tickets/repetido", camarero, repetido).andExpect(status().isForbidden());
        pide(HttpMethod.POST, "/api/cobro/tickets/repetido", encargada, repetido).andExpect(status().isNoContent());
        pide(HttpMethod.POST, "/api/cobro/tickets/repetido", encargada, repetido).andExpect(status().isNoContent()); // si se perdió la respuesta

        List<Ticket> dos = en(() -> tickets.findAll());
        assertThat(dos).extracting(Ticket::getNumeroCompleto).containsExactlyInAnyOrder("TPV1-000001", "TPV1-000008");
        Ticket anulada = dos.stream().filter(t -> t.getNumero() == 8).findFirst().orElseThrow();
        assertThat(anulada.getFechaAnulacion()).isNotNull();
        // La hora es la del cobro en el TPV, no la de cuando llegó.
        String detalle = pide(HttpMethod.GET, "/api/cobro/tickets/" + anulada.getId(), encargada, null).andReturn().getResponse().getContentAsString();
        assertThat(LocalDateTime.parse(JsonPath.read(detalle, "$.hora"))).isEqualTo(cobrada);
        assertThat(anulada.getTotalConIva()).isEqualByComparingTo("6.00");
        assertThat(en(() -> registros.findAll().stream().map(RegistroFacturacion::getOperacion).toList()))
                .containsExactly(OperacionRegistro.ALTA, OperacionRegistro.ALTA, OperacionRegistro.ANULACION);
        pide(HttpMethod.GET, "/api/caja/hoy", encargada, null).andExpect(jsonPath("$.totalEfectivo").value(0.0)).andExpect(jsonPath("$.totalTarjeta").value(6.0));
        String hoy = java.time.LocalDate.now().toString();
        pide(HttpMethod.GET, "/api/informes/ventas?desde=" + hoy + "&hasta=" + hoy, admin, null).andExpect(jsonPath("$.total").value(6.0));
        // La serie sigue detrás: no se vuelve a dar ese número.
        pedir(caldo);
        cobrar("6.00", "");
        assertThat(en(() -> tickets.findAll().stream().mapToLong(Ticket::getNumero).max().orElse(0))).isEqualTo(9);
    }

    // ── Mesa fantasma ───────────────────────────────────────────

    @Test
    void pedirLaCuentaDeUnaMesaYaCobrada_noLaDejaEsperandoCobro() throws Exception {
        pedir(caldo);
        cobrar("6.00", "");
        cuenta().andExpect(jsonPath("$.totalConIva").value(0.0)).andExpect(jsonPath("$.pendiente").value(0.0));
        assertThat(estado()).isEqualTo(EstadoMesa.LIBRE);
        assertThat(en(() -> tickets.count())).isEqualTo(1);
        pide(HttpMethod.POST, "/api/cobro/pagar", encargada, "{\"mesaNumero\":2,\"metodoPago\":\"EFECTIVO\",\"importe\":6,\"numeroTicket\":8}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("La mesa 2 no tiene nada por cobrar: ya la han cobrado."));
        // Una que ya se hubiera quedado así se arregla sola.
        en(() -> { mesas.findById(mesa).orElseThrow().setEstado(EstadoMesa.ESPERANDO_COBRO); return null; });
        cuenta();
        assertThat(estado()).isEqualTo(EstadoMesa.LIBRE);
    }

    // ── Cobrar con platos por salir ─────────────────────────────

    @Test
    void loCobrado_bajaDelInventarioAunqueCocinaNoLoDespache_yUnaSolaVez() throws Exception {
        pedir(codillo);
        cobrar("16.00", "");
        assertThat(codillos()).isEqualByComparingTo("39");
        pedir(codillo);
        cobrar("16.00", ",\"sigueEnCocina\":true");
        assertThat(codillos()).isEqualByComparingTo("38");
        Object id = JsonPath.read(pide(HttpMethod.GET, "/api/comandas/activas", encargada, null).andReturn().getResponse().getContentAsString(), "$[0].id");
        despachar(id);
        assertThat(codillos()).isEqualByComparingTo("38");
    }

    @Test
    void sinDecirNada_loCobradoSeVaDeCocina() throws Exception {
        pedir(caldo, codillo);
        cobrar("22.00", "");
        pide(HttpMethod.GET, "/api/comandas/activas", encargada, null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void siSigueEnCocina_laMesaQuedaLibre_saleTodo_yNoSeMezclaConLosSiguientes() throws Exception {
        pedir(caldo, codillo, vino); // el codillo espera a que lo marchen
        cobrar("36.00", ",\"sigueEnCocina\":true");
        assertThat(estado()).isEqualTo(EstadoMesa.LIBRE);
        pide(HttpMethod.GET, "/api/comandas/activas", encargada, null).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].pagada").value(true))
                .andExpect(jsonPath("$[0].porRecoger").value(true)).andExpect(jsonPath("$[0].lineas[?(@.retenida == true)]").isEmpty());

        pedir(caldo); // se sienta otra gente
        cuenta().andExpect(jsonPath("$.totalConIva").value(6.0));
        String activas = pide(HttpMethod.GET, "/api/comandas/activas", encargada, null).andExpect(jsonPath("$.length()").value(2)).andReturn().getResponse().getContentAsString();
        Object cobrada = ((List<?>) JsonPath.read(activas, "$[?(@.pagada == true)].id")).getFirst();
        despachar(cobrada);
        for (String estacion : List.of("COCINA", "BARRA")) pide(HttpMethod.PATCH, "/api/comandas/" + cobrada + "/entregar?responsable=" + estacion, encargada, null).andExpect(status().isOk());
        pide(HttpMethod.GET, "/api/comandas/activas", encargada, null).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].pagada").value(false));
    }

    @Test
    void laCuentaDiceQueEstacionesTienenPantalla() throws Exception {
        pedir(caldo);
        cuenta().andExpect(jsonPath("$.pantallas").isEmpty());
        equipo("COCINA");
        cuenta().andExpect(jsonPath("$.pantallas[0]").value("COCINA")).andExpect(jsonPath("$.pantallas.length()").value(1));
    }

    @Test
    void elAvisoDeRaciones_sinDecimalesQueSobran() throws Exception {
        en(() -> { platos.findById(caldo).orElseThrow().setRacionesDisponibles(new BigDecimal("2")); return null; });
        pide(HttpMethod.POST, "/api/comandas", camarero, "{\"mesaId\":" + mesa + ",\"lineas\":[{\"platoId\":" + caldo + ",\"cantidad\":3}]}")
                .andExpect(jsonPath("$.avisos[0]").value("Solo quedaban 2 raciones de 'Caldo', se han ajustado."));
    }
}
