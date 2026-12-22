package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** La pantalla «Hoy» y lo que cambia solo cada mañana, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class JornadaIntegracionTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 12, 21);

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;
    @Autowired private JornadaService jornada;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private MesaRepository mesas;
    @Autowired private PlatoRepository platos;
    @Autowired private MenuPlatoRepository menuPlatos;
    @Autowired private ComandaRepository comandas;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;
    @Autowired private SerieTicketRepository series;

    private Restaurante r;
    private String admin, encargado, camarero;
    private long mesaId, codillo, caldo;

    private <T> T en(Restaurante de, Supplier<T> accion) {
        TenantContext.set(de.getId());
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

    private long crea(String ruta, String cuerpo) throws Exception {
        return ((Number) lee(pide(post(ruta), admin, cuerpo).andExpect(status().isCreated()), "$.id")).longValue();
    }

    private long plato(String nombre, CategoriaPlato categoria) throws Exception {
        return crea("/api/carta", "{'nombre':'" + nombre + "','precio':10,'categoria':'" + categoria + "'}");
    }

    private String entrar(String dispositivo, String nombre, String rol) throws Exception {
        long id = crea("/api/empleados", "{'nombre':'" + nombre + "','rol':'" + rol + "','pin':'1234'}");
        return lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + id + ",'pin':'1234'}"), "$.token");
    }

    @BeforeEach
    void preparar() throws Exception {
        r = nuevo();
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        mesaId = en(r, () -> mesas.save(Mesa.builder().numero(1).capacidad(4).build()).getId());
        codillo = plato("Codillo", CategoriaPlato.SEGUNDO);
        caldo = plato("Caldo", CategoriaPlato.PRIMERO);
        String dispositivo = lee(pide(post("/api/auth/dispositivo"), null,
                "{'codigo':'" + r.getCodigo() + "','pin':'9999','nombre':'Sala','tipo':'TPV'}"), "$.token");
        encargado = entrar(dispositivo, "Xosé", "ENCARGADO");
        camarero = entrar(dispositivo, "Ana", "CAMARERO");
        jornada.preparar(r.getId(), LUNES);
    }

    private Restaurante nuevo() {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        return restaurantes.save(new Restaurante("Test", "test-jo-" + sufijo, "JO" + sufijo, passwordEncoder.encode("9999"), true));
    }

    @AfterEach
    void limpiar() {
        limpiar(r);
    }

    private void limpiar(Restaurante de) {
        en(de, () -> {
            comandas.deleteAll();
            mesas.deleteAll();
            menuPlatos.deleteAll();
            platos.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.deleteById(de.getId());
    }

    private Plato leePlato(long id) {
        return en(r, () -> platos.findById(id).orElseThrow());
    }

    private ResultActions raciones(long id, String cantidad) throws Exception {
        return pide(patch("/api/carta/" + id + "/raciones").param("cantidad", cantidad), encargado, null);
    }

    private ResultActions habituales(long id, String cantidad) throws Exception {
        return pide(patch("/api/carta/" + id + "/raciones-habituales").param("cantidad", cantidad), encargado, null);
    }

    private ResultActions sugerir(long id, boolean activa, boolean soloHoy) throws Exception {
        return pide(patch("/api/carta/" + id + "/sugerencia").param("activa", "" + activa).param("soloHoy", "" + soloHoy), encargado, null);
    }

    @Test
    void elDiaEmpiezaALasSeis() {
        assertThat(JornadaService.dia(LocalDateTime.of(2026, 12, 22, 5, 59))).isEqualTo(LUNES);
        assertThat(JornadaService.dia(LocalDateTime.of(2026, 12, 22, 6, 0))).isEqualTo(LUNES.plusDays(1));
    }

    @Test
    void cadaManana_vuelvenLasRacionesHabituales_yLoDemasAgotadoSigueAgotado() throws Exception {
        habituales(codillo, "10").andExpect(status().isOk()).andExpect(jsonPath("$.racionesDisponibles").value(10));
        raciones(codillo, "0").andExpect(status().isNoContent());
        raciones(caldo, "0").andExpect(status().isNoContent());

        // El mismo día, ni aunque se repita la pasada, no cambia nada.
        jornada.preparar(r.getId(), LUNES);
        assertThat(leePlato(codillo).getDisponible()).isFalse();

        // Con el servidor apagado tres días, se pone al día de una vez.
        jornada.preparar(r.getId(), LUNES.plusDays(3));
        assertThat(leePlato(codillo).getRacionesDisponibles()).isEqualByComparingTo("10");
        assertThat(leePlato(codillo).getDisponible()).isTrue();
        assertThat(leePlato(caldo).getDisponible()).isFalse();

        raciones(codillo, "4");
        jornada.preparar(r.getId(), LUNES.plusDays(3));
        jornada.preparar(r.getId(), LUNES.plusDays(2)); // un reloj que se atrasa tampoco la repite
        assertThat(leePlato(codillo).getRacionesDisponibles()).isEqualByComparingTo("4");

        pide(patch("/api/carta/" + codillo + "/raciones-habituales"), encargado, null).andExpect(jsonPath("$.racionesHabituales").isEmpty())
                .andExpect(jsonPath("$.racionesDisponibles").value(4));
        habituales(codillo, "-1").andExpect(status().isBadRequest());
        raciones(codillo, "-1").andExpect(status().isBadRequest());
    }

    @Test
    void laPrimeraVezSoloApuntaElDia_yUnRestauranteNoAfectaAOtro() throws Exception {
        Restaurante otro = nuevo();
        try {
            Long suyo = en(otro, () -> platos.save(Plato.builder().nombre("Pulpo").precio(BigDecimal.TEN).categoria(CategoriaPlato.ENTRANTE)
                    .racionesHabituales(BigDecimal.TEN).racionesDisponibles(BigDecimal.ONE).build()).getId());
            habituales(codillo, "10");
            raciones(codillo, "2");
            assertThat(restaurantes.conJornadaAnteriorA(LUNES)).contains(otro.getId()).doesNotContain(r.getId());

            jornada.preparar(otro.getId(), LUNES);
            assertThat(en(otro, () -> platos.findById(suyo).orElseThrow().getRacionesDisponibles())).isEqualByComparingTo("1");
            jornada.preparar(otro.getId(), LUNES.plusDays(1));
            assertThat(en(otro, () -> platos.findById(suyo).orElseThrow().getRacionesDisponibles())).isEqualByComparingTo("10");
            assertThat(leePlato(codillo).getRacionesDisponibles()).isEqualByComparingTo("2");
        } finally {
            limpiar(otro);
        }
    }

    @Test
    void sugerencias_laDeHoySeQuitaSola_laDeSiempreNo_yElPlatoDeHoyQuedaGuardado() throws Exception {
        sugerir(codillo, true, true).andExpect(status().isOk()).andExpect(jsonPath("$.sugerenciaSoloHoy").value(true));
        sugerir(caldo, true, false).andExpect(jsonPath("$.sugerenciaSoloHoy").value(false));
        long bonito = ((Number) lee(pide(post("/api/carta"), encargado,
                "{'nombre':'Bonito','precio':18,'categoria':'SUGERENCIA','sugerencia':true,'sugerenciaSoloHoy':true}").andExpect(status().isCreated()), "$.id")).longValue();
        String publica = "/api/public/" + r.getSlug() + "/carta";
        pide(get(publica), null, null).andExpect(jsonPath("$.length()").value(3));

        // Quien reenvía el plato sin saber de «solo hoy» no lo cambia.
        pide(put("/api/carta/" + codillo), admin, "{'nombre':'Codillo','precio':11,'categoria':'SEGUNDO','sugerencia':true}")
                .andExpect(jsonPath("$.sugerenciaSoloHoy").value(true));

        jornada.preparar(r.getId(), LUNES.plusDays(1));
        assertThat(leePlato(codillo).getSugerencia()).isFalse();
        assertThat(leePlato(codillo).getDisponible()).isTrue(); // sigue en su categoría
        assertThat(leePlato(caldo).getSugerencia()).isTrue();
        assertThat(leePlato(bonito).guardada()).isTrue();
        pide(get(publica), null, null).andExpect(jsonPath("$.length()").value(2));
        pide(post("/api/comandas"), camarero, "{'mesaId':" + mesaId + ",'lineas':[{'platoId':" + bonito + ",'cantidad':1}]}").andExpect(status().isBadRequest());

        // Otro día vuelve con un toque, y agotarlo no es guardarlo.
        sugerir(bonito, true, true).andExpect(jsonPath("$.disponible").value(true));
        raciones(bonito, "0");
        assertThat(leePlato(bonito).guardada()).isFalse();
        jornada.preparar(r.getId(), LUNES.plusDays(2));
        sugerir(bonito, true, false).andExpect(jsonPath("$.disponible").value(true)).andExpect(jsonPath("$.racionesDisponibles").isEmpty());
        jornada.preparar(r.getId(), LUNES.plusDays(3));
        assertThat(leePlato(bonito).getDisponible()).isTrue();
        // Ponerlo disponible desde la carta también lo recupera.
        sugerir(bonito, false, false).andExpect(jsonPath("$.disponible").value(false));
        pide(patch("/api/carta/" + bonito + "/disponibilidad").param("disponible", "true"), encargado, null).andExpect(status().isNoContent());
        assertThat(leePlato(bonito).guardada()).isFalse();
    }

    private String menu(String dias, boolean disponible, long plato) {
        return "{'nombre':'Menú','precio':14,'disponible':" + disponible + ",'platos':[{'platoId':" + plato + ",'parte':'PRIMERO','suplemento':0}]"
                + (dias == null ? "" : ",'dias':" + dias) + "}";
    }

    @Test
    void menu_saleSusDias_yQuitarloValeSoloParaHoy() throws Exception {
        DayOfWeek hoy = JornadaService.dia(LocalDateTime.now()).getDayOfWeek();
        long aMano = crea("/api/menus", menu(null, true, caldo));
        long laborables = crea("/api/menus", menu("['MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY']", true, caldo));
        assertThat(leePlato(laborables).getDisponible()).isEqualTo(hoy.getValue() <= 5);
        // Uno que hoy no toca nace apagado aunque se pida encendido.
        long otroDia = crea("/api/menus", menu("['" + hoy.plus(1) + "']", true, caldo));
        assertThat(leePlato(otroDia).getDisponible()).isFalse();

        jornada.preparar(r.getId(), LUNES.plusDays(4)); // viernes, festivo: se quita
        assertThat(leePlato(laborables).getDisponible()).isTrue();
        pide(patch("/api/carta/" + laborables + "/disponibilidad").param("disponible", "false"), encargado, null);
        // Cambiar los platos sin tocar los días respeta lo decidido para hoy, también si no se mandan.
        pide(put("/api/menus/" + laborables), encargado, menu(null, false, codillo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.disponible").value(false)).andExpect(jsonPath("$.dias.length()").value(5));

        jornada.preparar(r.getId(), LUNES.plusDays(5)); // sábado
        assertThat(leePlato(laborables).getDisponible()).isFalse();
        assertThat(leePlato(aMano).getDisponible()).isTrue();
        jornada.preparar(r.getId(), LUNES.plusDays(7)); // lunes
        assertThat(leePlato(laborables).getDisponible()).isTrue();
    }

    @Test
    void platoSoloDelMenu_noSePideSuelto_peroSiDentro() throws Exception {
        long lentejas = ((Number) lee(pide(post("/api/carta"), encargado,
                "{'nombre':'Lentejas','categoria':'PRIMERO','soloMenu':true,'sugerencia':true,'accesoDirecto':true,'alergenos':['APIO']}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.precio").value(0))
                .andExpect(jsonPath("$.sugerencia").value(false)).andExpect(jsonPath("$.accesoDirecto").value(false)), "$.id")).longValue();
        String suelto = "{'mesaId':" + mesaId + ",'lineas':[{'platoId':" + lentejas + ",'cantidad':1}]}";
        pide(post("/api/comandas"), camarero, suelto).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("solo se sirve dentro del menú")));
        sugerir(lentejas, true, true).andExpect(status().isBadRequest());

        long menu = crea("/api/menus", menu("[]", true, lentejas));
        pide(post("/api/comandas"), camarero, "{'mesaId':" + mesaId + ",'lineas':[{'platoId':" + menu
                + ",'cantidad':1,'menu':[{'parte':'PRIMERO','platoId':" + lentejas + "}]}]}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lineas.length()").value(2)).andExpect(jsonPath("$.lineas[0].precioUnitario").value(14));
        // La carta pública lo manda marcado: el diálogo del menú necesita sus extras.
        pide(get("/api/public/" + r.getSlug() + "/carta"), null, null).andExpect(jsonPath("$[?(@.nombre=='Lentejas')].soloMenu").value(true));
        // Deja de ser solo del menú y vuelve a tener precio.
        pide(put("/api/carta/" + lentejas), admin, "{'nombre':'Lentejas','precio':7,'categoria':'PRIMERO','soloMenu':false}").andExpect(jsonPath("$.precio").value(7));
        pide(post("/api/comandas"), camarero, suelto).andExpect(status().isCreated());
    }

    @Test
    void laCartaLaCambianElDuenoYElEncargado_yElInventarioSoloElDueno() throws Exception {
        String ruta = "/api/carta/" + codillo, cuerpo = "{'nombre':'Codillo','precio':1,'categoria':'SEGUNDO'}";
        pide(get(ruta), camarero, null).andExpect(status().isOk());
        pide(get("/api/menus"), camarero, null).andExpect(status().isOk());
        for (MockHttpServletRequestBuilder b : List.of(put(ruta), post("/api/carta"), delete(ruta), patch(ruta + "/raciones"), patch(ruta + "/raciones-habituales"),
                patch(ruta + "/disponibilidad").param("disponible", "false"), patch(ruta + "/sugerencia").param("activa", "true"), post("/api/menus")))
            pide(b, camarero, cuerpo).andExpect(status().isForbidden());
        assertThat(leePlato(codillo).getPrecio()).isEqualByComparingTo("10");

        pide(put(ruta), encargado, cuerpo).andExpect(status().isOk());
        pide(delete(ruta), encargado, null).andExpect(status().isForbidden());
        for (String quien : List.of(camarero, encargado)) {
            pide(get("/api/inventario"), quien, null).andExpect(status().isForbidden());
            pide(post("/api/inventario"), quien, "{'nombreIngrediente':'Sal','cantidad':1,'unidad':'kg'}").andExpect(status().isForbidden());
            pide(post("/api/plato-ingredientes"), quien, "{}").andExpect(status().isForbidden());
            pide(post("/api/media/platos"), quien, null).andExpect(status().isForbidden());
        }
        pide(get("/api/inventario"), admin, null).andExpect(status().isOk());
        pide(delete(ruta), admin, null).andExpect(status().isNoContent());
    }
}
