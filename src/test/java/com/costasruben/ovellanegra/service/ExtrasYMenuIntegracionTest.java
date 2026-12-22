package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.LineaComanda;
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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Extras, alergias y menú del día de la carta a la factura, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class ExtrasYMenuIntegracionTest {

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
    @Autowired private GrupoOpcionesRepository grupos;
    @Autowired private MenuPlatoRepository menuPlatos;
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
        r = restaurantes.save(new Restaurante("Test", "test-ex-" + sufijo, "EX" + sufijo, passwordEncoder.encode("9999"), false));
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
            pagoLineas.deleteAll();
            tickets.deleteAll();
            anuladas.deleteAll();
            comandas.deleteAll();
            mesas.deleteAll();
            menuPlatos.deleteAll();
            platos.deleteAll();
            grupos.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.delete(r);
    }

    private ResultActions pedir(String linea) throws Exception {
        return pide(post("/api/comandas"), camarero, "{'mesaId':" + mesaId + ",'lineas':[" + linea + "]}");
    }

    private static final String PUNTO = "{'nombre':'Punto de la carne','minimo':1,'maximo':1,'paraTodos':false,'orden':0,"
            + "'opciones':[{'nombre':'Poco hecha','suplemento':0,'disponible':true},{'nombre':'Muy hecha','suplemento':0,'disponible':true}]}";
    private static final String SALSAS = "{'nombre':'Salsas','minimo':0,'maximo':2,'paraTodos':true,'orden':1,"
            + "'opciones':[{'nombre':'Alioli','suplemento':1.50,'disponible':true},{'nombre':'Brava','suplemento':1,'disponible':true},"
            + "{'nombre':'Trufa','suplemento':4,'disponible':false}]}";

    @Test
    void extras_obligatoriosConSuplementoYAlergias_hastaLaCuenta() throws Exception {
        pide(post("/api/opciones"), camarero, SALSAS).andExpect(status().isForbidden());
        ResultActions punto = pide(post("/api/opciones"), admin, PUNTO).andExpect(status().isCreated());
        ResultActions salsas = pide(post("/api/opciones"), admin, SALSAS).andExpect(status().isCreated());
        long poco = id(punto, "$.opciones[0].id"), mucho = id(punto, "$.opciones[1].id");
        long alioli = id(salsas, "$.opciones[0].id"), brava = id(salsas, "$.opciones[1].id"), trufa = id(salsas, "$.opciones[2].id");
        pide(put("/api/carta/" + codillo), admin, "{'nombre':'Codillo','precio':16,'categoria':'SEGUNDO','grupoIds':[" + id(punto, "$.id") + "]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.grupoIds.length()").value(1));
        pide(put("/api/carta/" + codillo), admin, "{'nombre':'Codillo','precio':16,'categoria':'SEGUNDO','grupoIds':[999999999]}")
                .andExpect(status().isBadRequest());

        String base = "{'platoId':" + codillo + ",'cantidad':2";
        pedir(base + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Falta elegir «Punto de la carne» en 'Codillo'."));
        pedir(base + ",'opcionIds':[" + poco + "," + mucho + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("En «Punto de la carne» se eligen como mucho 1."));
        pedir(base + ",'opcionIds':[" + poco + "," + trufa + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("'Trufa' no está disponible ahora."));
        // El punto de la carne no es para el caldo.
        pedir("{'platoId':" + caldo + ",'cantidad':1,'opcionIds':[" + poco + "]}").andExpect(status().isBadRequest());

        pedir(base + ",'opcionIds':[" + poco + "," + alioli + "," + brava + "," + brava + "],'alergias':['GLUTEN']}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lineas[0].precioUnitario").value(18.5))
                .andExpect(jsonPath("$.lineas[0].detalle", contains("Poco hecha", "Alioli", "Brava")))
                .andExpect(jsonPath("$.lineas[0].alergias", contains("GLUTEN")));

        // Cambiar o borrar el grupo no toca lo que ya se pidió.
        pide(delete("/api/opciones/" + id(salsas, "$.id")), admin, null).andExpect(status().isNoContent());
        pide(delete("/api/opciones/" + id(punto, "$.id")), admin, null).andExpect(status().isNoContent());
        pide(get("/api/carta/" + codillo), admin, null).andExpect(jsonPath("$.grupoIds.length()").value(0));
        pide(post("/api/cobro/ticket/1"), camarero, null).andExpect(jsonPath("$.totalConIva").value(37.0))
                .andExpect(jsonPath("$.lineas[0].detalle.length()").value(3));
        ResultActions pago = pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':1,'metodoPago':'TARJETA','importe':37}").andExpect(status().isOk());
        pide(get("/api/cobro/tickets/" + id(pago, "$.id")), admin, null)
                .andExpect(jsonPath("$.lineas[0].detalle", contains("Poco hecha", "Alioli", "Brava")));
    }

    @Test
    void grupoMalPuesto_noSeGuarda_yAlEditarConservaSusOpciones() throws Exception {
        for (String mal : List.of(PUNTO.replace("'maximo':1", "'maximo':0"), PUNTO.replace("'minimo':1", "'minimo':2"),
                SALSAS.replace("'minimo':0", "'minimo':1"), "{'nombre':'X','minimo':0,'maximo':1,'paraTodos':false,'orden':0,'opciones':[]}",
                PUNTO.replace("'suplemento':0", "'suplemento':-1")))
            pide(post("/api/opciones"), admin, mal).andExpect(status().isBadRequest());

        ResultActions g = pide(post("/api/opciones"), admin, PUNTO);
        long id = id(g, "$.id"), poco = id(g, "$.opciones[0].id");
        pide(put("/api/opciones/" + id), admin, "{'nombre':'Punto','minimo':0,'maximo':1,'paraTodos':false,'orden':0,'opciones':["
                + "{'nombre':'Al punto','suplemento':0,'disponible':true},{'id':" + poco + ",'nombre':'Poco','suplemento':0.5,'disponible':true}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.opciones.length()").value(2)).andExpect(jsonPath("$.opciones[1].id").value(poco));
        pide(get("/api/opciones"), camarero, null).andExpect(jsonPath("$[0].opciones[0].nombre").value("Al punto"))
                .andExpect(jsonPath("$[0].opciones[1].suplemento").value(0.5));
        pide(put("/api/opciones/" + id), admin, PUNTO.replace("{'nombre':'Poco hecha'", "{'id':999999999,'nombre':'Poco hecha'")).andExpect(status().isNotFound());
    }

    private long crearMenu() throws Exception {
        return id(pide(post("/api/menus"), admin, "{'nombre':'Menú del día','precio':14,'disponible':true,'platos':["
                + "{'platoId':" + caldo + ",'parte':'PRIMERO','suplemento':0},{'platoId':" + codillo + ",'parte':'SEGUNDO','suplemento':2.50},"
                + "{'platoId':" + tarta + ",'parte':'POSTRE','suplemento':0},{'platoId':" + cana + ",'parte':'BEBIDA','suplemento':0}]}")
                .andExpect(status().isCreated()), "$.id");
    }

    private String eleccion(long menu, int cantidad) {
        return "{'platoId':" + menu + ",'cantidad':" + cantidad + ",'menu':[{'parte':'PRIMERO','platoId':" + caldo + "},{'parte':'SEGUNDO','platoId':"
                + codillo + ",'alergias':['LACTEOS']},{'parte':'BEBIDA','platoId':" + cana + "}]}";
    }

    @Test
    void menuDelDia_unaLineaEnLaCuenta_yCadaPlatoEnSuCurso() throws Exception {
        long menu = crearMenu();
        ResultActions comanda = pedir(eleccion(menu, 2)).andExpect(status().isCreated()).andExpect(jsonPath("$.lineas.length()").value(8));
        String deMenu = "$.lineas[?(@.deMenu==true && @.platoNombre=='%s')]";
        comanda.andExpect(jsonPath(String.format(deMenu, "Codillo") + ".retenida", contains(true, true)))
                .andExpect(jsonPath(String.format(deMenu, "Caldo") + ".retenida", contains(false, false)))
                .andExpect(jsonPath(String.format(deMenu, "Caña") + ".retenida", contains(false, false)))
                .andExpect(jsonPath("$.lineas[?(@.platoId==" + menu + ")].entregada", contains(true, true)))
                .andExpect(jsonPath("$.lineas[?(@.platoId==" + menu + ")].precioUnitario", contains(16.5, 16.5)));

        // Cocina no despacha la línea del menú ni la sala la sirve: la comanda sigue pendiente.
        assertThat(JsonPath.<String>read(pide(get("/api/comandas/mesa/" + mesaId), camarero, null).andReturn().getResponse().getContentAsString(),
                "$[0].estado")).isEqualTo("PENDIENTE");

        pide(post("/api/cobro/ticket/1"), camarero, null).andExpect(jsonPath("$.totalConIva").value(33.0))
                .andExpect(jsonPath("$.lineas.length()").value(2))
                .andExpect(jsonPath("$.lineas[0].detalle", contains("Caldo", "Codillo", "Caña")));
        // Por platos: uno paga su menú; el otro menú sigue pendiente entero.
        long linea = id(pide(get("/api/cobro/ticket/1"), camarero, null), "$.lineas[0].id");
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':1,'metodoPago':'EFECTIVO','importe':16.5,'lineas':[{'lineaId':" + linea + ",'cantidad':1}]}")
                .andExpect(jsonPath("$.pendiente").value(16.5));
        ResultActions fin = pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':1,'metodoPago':'TARJETA','importe':16.5}")
                .andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/cobro/tickets/" + id(fin, "$.id")), admin, null).andExpect(jsonPath("$.lineas.length()").value(2));
    }

    @Test
    void menuDelDia_seAnulaEntero_yUnPlatoSueltoNo() throws Exception {
        long menu = crearMenu();
        enRestaurante(() -> { platos.findById(codillo).orElseThrow().setRacionesDisponibles(new BigDecimal("1")); return null; });
        ResultActions comanda = pedir(eleccion(menu, 1)).andExpect(status().isCreated());
        long comandaId = id(comanda, "$.id");
        List<Integer> suyo = lee(comanda, "$.lineas[?(@.platoNombre=='Codillo')].id"), linea = lee(comanda, "$.lineas[?(@.platoId==" + menu + ")].id");
        assertThat(enRestaurante(() -> platos.findById(codillo).orElseThrow().getDisponible())).isFalse();

        String anular = "/api/comandas/" + comandaId + "/lineas/%d/anular";
        pide(post(String.format(anular, suyo.get(0))), camarero, "{'cantidad':1}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("anula el menú entero")));
        // Con algo ya empezado en cocina, el camarero no puede con el menú.
        List<Integer> caldos = lee(comanda, "$.lineas[?(@.platoNombre=='Caldo')].id");
        pide(post("/api/comandas/" + comandaId + "/lineas/estado"), camarero, "{'lineaIds':[" + caldos.get(0) + "],'estado':'EN_PREPARACION'}").andExpect(status().isOk());
        pide(post(String.format(anular, linea.get(0))), camarero, "{'cantidad':1}").andExpect(status().isForbidden());
        pide(post(String.format(anular, linea.get(0))), admin, "{'cantidad':1,'motivo':'Se fueron'}").andExpect(status().isNoContent());
        assertThat(enRestaurante(() -> mesas.findById(mesaId).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);
        assertThat(enRestaurante(() -> platos.findById(codillo).orElseThrow().getRacionesDisponibles())).isEqualByComparingTo("1");
    }

    @Test
    void menuDelDia_loQueNoSePuedePedirNiGuardar() throws Exception {
        long menu = crearMenu();
        pedir("{'platoId':" + menu + ",'cantidad':1}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Elige los platos de «Menú del día»."));
        pedir("{'platoId':" + menu + ",'cantidad':1,'menu':[{'parte':'PRIMERO','platoId':" + codillo + "}]}").andExpect(status().isBadRequest());
        pedir("{'platoId':" + menu + ",'cantidad':1,'menu':[{'parte':'PRIMERO','platoId':" + caldo + "},{'parte':'PRIMERO','platoId':" + caldo + "}]}")
                .andExpect(status().isBadRequest());

        pide(post("/api/menus"), camarero, "{}").andExpect(status().isForbidden());
        pide(post("/api/menus"), admin, "{'nombre':'X','precio':1,'disponible':true,'platos':[]}").andExpect(status().isBadRequest());
        pide(post("/api/menus"), admin, "{'nombre':'X','precio':1,'disponible':true,'platos':[{'platoId':" + menu + ",'parte':'PRIMERO','suplemento':0}]}")
                .andExpect(status().isBadRequest());
        pide(put("/api/menus/" + codillo), admin, "{'nombre':'X','precio':1,'disponible':true,'platos':[{'platoId':" + caldo + ",'parte':'PRIMERO','suplemento':0}]}")
                .andExpect(status().isNotFound());
        pide(post("/api/carta"), admin, "{'nombre':'X','precio':1,'categoria':'MENU'}").andExpect(status().isBadRequest());

        // Un plato del menú no se borra sin sacarlo antes; el menú sin vender, sí.
        pide(delete("/api/carta/" + caldo), admin, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("Menú del día")));
        pide(get("/api/public/" + r.getSlug() + "/menus"), null, null).andExpect(jsonPath("$[0].platos.length()").value(4));
        pide(put("/api/menus/" + menu), admin, "{'nombre':'Menú','precio':15,'disponible':false,'platos':[{'platoId':" + caldo + ",'parte':'PRIMERO','suplemento':0}]}")
                .andExpect(status().isOk());
        pide(get("/api/public/" + r.getSlug() + "/menus"), null, null).andExpect(jsonPath("$.length()").value(0));
        pide(delete("/api/carta/" + menu), admin, null).andExpect(status().isNoContent());
        pide(delete("/api/carta/" + caldo), admin, null).andExpect(status().isNoContent());
    }

    @Test
    void sinConexion_unExtraQueYaNoExisteSeAvisaPeroNoSeRechaza_yUnPlatoVendidoNoSeBorra() throws Exception {
        ResultActions salsas = pide(post("/api/opciones"), admin, SALSAS);
        long alioli = id(salsas, "$.opciones[0].id"), trufa = id(salsas, "$.opciones[2].id");
        String linea = "{'platoId':" + codillo + ",'cantidad':1,'opcionIds':[" + alioli + "," + trufa + ",999999999]}";
        pide(post("/api/comandas"), camarero, "{'mesaId':" + mesaId + ",'creadaSinConexion':true,'lineas':[" + linea + "]}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lineas[0].precioUnitario").value(21.5)).andExpect(jsonPath("$.avisos.length()").value(2));
        pide(delete("/api/carta/" + codillo), admin, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("ya se ha vendido")));
        List<LineaComanda> guardadas = enRestaurante(() -> comandas.findComandasActivasPorMesa(mesaId).getFirst().getLineas());
        assertThat(guardadas).hasSize(1);
    }
}
