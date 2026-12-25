package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Dos hamburgueserías del mismo dueño y una pulpería. Lo que más importa: la carta se iguala, pero lo que se vende en
 * una no descuenta nada en la otra.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CartaComunIntegracionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private TenantRunner tenantRunner;
    @Autowired private CartaComunService servicio;
    @Autowired private JornadaService jornada;
    @Autowired private PropietarioRepository propietarios;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private PlatoRepository platos;
    @Autowired private GrupoOpcionesRepository grupos;
    @Autowired private MenuPlatoRepository menuPlatos;
    @Autowired private InventarioRepository inventario;
    @Autowired private PlatoIngredienteRepository recetas;
    @Autowired private MesaRepository mesas;
    @Autowired private ComandaRepository comandas;
    @Autowired private OperacionIdempotenteRepository operaciones;

    private final String sufijo = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private Propietario ana, bea;
    private Restaurante centro, playa, pulperia, ajeno;
    private String dueno, enCentro, enPlaya;
    private Long clasica, salsas, conQueso;

    @BeforeEach
    void preparar() {
        ana = propietarios.save(new Propietario("Ana", "CA" + sufijo, "x"));
        bea = propietarios.save(new Propietario("Bea", "CB" + sufijo, "x"));
        centro = local("Centro", ana);
        playa = local("Playa", ana);
        pulperia = local("Pulperia", ana);
        ajeno = local("Ajeno", bea);
        dueno = jwtService.generarTokenPropietario(ana.getCodigo(), ana.getId());
        enCentro = jwtService.generarToken(centro.getCodigo(), centro.getId());
        enPlaya = jwtService.generarToken(playa.getCodigo(), playa.getId());
        en(centro, () -> {
            GrupoOpciones g = new GrupoOpciones();
            g.cambiar("Salsas", 0, 2, false, 0);
            Opcion queso = new Opcion(g);
            queso.cambiar("Queso", new BigDecimal("1.00"), true, 0);
            g.getOpciones().add(queso);
            grupos.saveAndFlush(g);
            salsas = g.getId();
            conQueso = g.getOpciones().getFirst().getId();
            clasica = platos.save(plato("Clásica", CategoriaPlato.SEGUNDO, "10.00").alergenos(new HashSet<>(Set.of(Alergeno.GLUTEN)))
                    .grupoIds(new HashSet<>(Set.of(salsas))).imagenUrl("/uploads/" + centro.getId() + "/platos/a.jpg").build()).getId();
            platos.save(plato("Patatas", CategoriaPlato.ENTRANTE, "4.00").build());
            return null;
        });
    }

    private static Plato.PlatoBuilder plato(String nombre, CategoriaPlato c, String precio) {
        return Plato.builder().nombre(nombre).categoria(c).precio(new BigDecimal(precio));
    }

    private Restaurante local(String nombre, Propietario p) {
        Restaurante r = new Restaurante(nombre, "cc-" + nombre.toLowerCase() + "-" + sufijo.toLowerCase(), "C" + nombre.charAt(1) + sufijo + nombre.length() + nombre.charAt(0), "x", true);
        r.setPropietarioId(p.getId());
        r = restaurantes.save(r);
        en(r, () -> mesas.save(Mesa.builder().numero(1).capacidad(4).build()));
        return r;
    }

    @AfterEach
    void limpiar() {
        for (Restaurante r : List.of(centro, playa, pulperia, ajeno)) {
            en(r, () -> {
                comandas.deleteAll();
                menuPlatos.deleteAll();
                recetas.deleteAll();
                platos.deleteAll();
                grupos.deleteAll();
                inventario.deleteAll();
                mesas.deleteAll();
                operaciones.deleteAll();
                return null;
            });
            restaurantes.deleteById(r.getId());
        }
        propietarios.deleteAll(List.of(ana, bea));
    }

    private <T> T en(Restaurante r, Supplier<T> accion) {
        return tenantRunner.enTenant(r.getId(), accion);
    }

    private ResultActions pide(HttpMethod metodo, String ruta, String token, String cuerpo) throws Exception {
        var b = request(metodo, ruta).header("Authorization", "Bearer " + token);
        if (cuerpo != null) b.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
        return mockMvc.perform(b);
    }

    private ResultActions seguir(Restaurante local, Restaurante modelo, boolean carta, boolean diseno, boolean precios) throws Exception {
        return pide(HttpMethod.PUT, "/api/propietario/locales/" + local.getId() + "/modelo", dueno,
                "{\"modeloId\":" + (modelo == null ? null : modelo.getId()) + ",\"carta\":" + carta + ",\"diseno\":" + diseno + ",\"precios\":" + precios + "}");
    }

    private Plato en(Restaurante r, String nombre) {
        return en(r, () -> {
            Plato p = platos.findAllConAlergenos().stream().filter(x -> x.getNombre().equals(nombre)).findFirst().orElse(null);
            if (p != null) { p.getGrupoIds().size(); p.getDiasMenu().size(); }
            return p;
        });
    }

    private void cambia(Restaurante r, String nombre, Consumer<Plato> que) {
        en(r, () -> { platos.findAll().stream().filter(p -> p.getNombre().equals(nombre)).forEach(que); return null; });
    }

    private List<String> carta(Restaurante r) {
        return en(r, () -> platos.findAll().stream().map(Plato::getNombre).sorted().toList());
    }

    private static final String CLASICA = "{\"nombre\":\"%s\",\"precio\":%s,\"categoria\":\"SEGUNDO\",\"alergenos\":[%s],\"grupoIds\":[%s]}";

    // ── Lo que pidió el dueño: nada se descuenta en el otro ─────

    private void vender(Restaurante r, String token, Long platoId, int cantidad) throws Exception {
        Long mesa = en(r, () -> mesas.findByNumero(1).orElseThrow().getId());
        String comanda = pide(HttpMethod.POST, "/api/comandas", token, "{\"mesaId\":" + mesa + ",\"marcharTodo\":true,\"lineas\":[{\"platoId\":" + platoId + ",\"cantidad\":" + cantidad + "}]}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        pide(HttpMethod.PATCH, "/api/comandas/" + JsonPath.read(comanda, "$.id") + "/estado?estado=LISTA", token, null).andExpect(status().isOk());
    }

    private void contar(Restaurante r, String raciones, String carne) {
        en(r, () -> {
            Plato p = platos.findAll().stream().filter(x -> x.getNombre().equals("Clásica")).findFirst().orElseThrow();
            p.setRacionesDisponibles(new BigDecimal(raciones));
            p.setRacionesHabituales(new BigDecimal("30"));
            Inventario i = inventario.save(Inventario.builder().nombreIngrediente("Carne").unidad("ud").cantidad(new BigDecimal(carne)).stockMinimo(BigDecimal.ONE).build());
            recetas.save(PlatoIngrediente.builder().plato(p).ingrediente(i).cantidadUsada(BigDecimal.ONE).build());
            return null;
        });
    }

    private void quedan(Restaurante r, String raciones, String carne) {
        assertThat(en(r, "Clásica").getRacionesDisponibles()).isEqualByComparingTo(raciones);
        assertThat(en(r, () -> inventario.findAll().getFirst().getCantidad())).isEqualByComparingTo(carne);
    }

    @Test
    void venderEnUno_noDescuentaRacionesNiInventarioEnElOtro() throws Exception {
        seguir(playa, centro, true, true, true).andExpect(status().isNoContent());
        contar(centro, "10", "50");
        contar(playa, "8", "20");

        vender(centro, enCentro, clasica, 3);
        quedan(centro, "7", "47");
        quedan(playa, "8", "20");

        vender(playa, enPlaya, en(playa, "Clásica").getId(), 8); // la última: se agota aquí
        quedan(playa, "0", "12");
        quedan(centro, "7", "47");
        assertThat(en(playa, "Clásica").getDisponible()).isFalse();
        assertThat(en(centro, "Clásica").getDisponible()).isTrue();

        // Cambiar la carta después tampoco devuelve ni quita nada.
        pide(HttpMethod.PUT, "/api/carta/" + clasica, enCentro, CLASICA.formatted("Clásica", "11.00", "\"GLUTEN\",\"HUEVOS\"", salsas)).andExpect(status().isOk());
        assertThat(en(playa, "Clásica").getPrecio()).isEqualByComparingTo("11.00");
        quedan(playa, "0", "12");
        quedan(centro, "7", "47");
        assertThat(en(playa, "Clásica").getDisponible()).isFalse();
        assertThat(en(playa, "Clásica").getRacionesHabituales()).isEqualByComparingTo("30");
    }

    @Test
    void losPlatosDelDia_nuncaViajan() throws Exception {
        en(centro, () -> {
            platos.save(plato("Cocido", CategoriaPlato.SUGERENCIA, "12.00").sugerencia(true).sugerenciaSoloHoy(true).build());
            platos.save(plato("Sopa", CategoriaPlato.PRIMERO, "0.00").soloMenu(true).build());
            platos.save(plato("Menú del día", CategoriaPlato.MENU, "13.00").diasMenu(new HashSet<>(Set.of(DayOfWeek.MONDAY))).build());
            return null;
        });
        en(playa, () -> platos.save(plato("Paella", CategoriaPlato.SUGERENCIA, "14.00").sugerencia(true).build()));
        seguir(playa, centro, true, false, true).andExpect(status().isNoContent());
        assertThat(carta(playa)).containsExactly("Clásica", "Paella", "Patatas");
        assertThat(en(playa, "Paella").getSugerencia()).isTrue();

        // Lo que se decide para hoy en el modelo se queda en el modelo.
        pide(HttpMethod.PATCH, "/api/carta/" + clasica + "/sugerencia?activa=true", enCentro, null).andExpect(status().isOk());
        pide(HttpMethod.PATCH, "/api/carta/" + clasica + "/raciones?cantidad=0", enCentro, null).andExpect(status().is2xxSuccessful());
        servicio.repasar();
        Plato p = en(playa, "Clásica");
        assertThat(p.getSugerencia()).isFalse();
        assertThat(p.getDisponible()).isTrue();
        assertThat(p.getRacionesDisponibles()).isNull();
    }

    @Test
    void igualarMientrasSeVende_noDevuelveLasRaciones() throws Exception {
        seguir(playa, centro, true, false, true);
        contar(playa, "5", "20");
        en(playa, () -> {
            Plato leido = platos.findAll().stream().filter(p -> p.getNombre().equals("Clásica")).findFirst().orElseThrow(); // con 5
            en(playa, () -> { cambia(playa, "Clásica", p -> p.setRacionesDisponibles(new BigDecimal("4"))); return null; }); // otro la vende
            leido.setDescripcion("Con pan de masa madre");
            return null;
        });
        assertThat(en(playa, "Clásica").getDescripcion()).isEqualTo("Con pan de masa madre");
        assertThat(en(playa, "Clásica").getRacionesDisponibles()).isEqualByComparingTo("4");
    }

    // ── Qué se iguala ───────────────────────────────────────────

    @Test
    void laCartaLlegaYSigueLosCambios_yElTercerLocalNiSeEntera() throws Exception {
        en(playa, () -> { platos.save(plato("CLASICA ", CategoriaPlato.PRIMERO, "9.00").build()); return platos.save(plato("Fish & chips", CategoriaPlato.SEGUNDO, "13.00").build()); });
        Long suya = en(playa, "CLASICA ").getId();

        pide(HttpMethod.GET, "/api/propietario/locales/" + playa.getId() + "/modelo?modeloId=" + centro.getId(), dueno, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.coinciden[0]").value("Clásica")).andExpect(jsonPath("$.nuevos[0]").value("Patatas"))
                .andExpect(jsonPath("$.soloAqui[0]").value("Fish & chips")).andExpect(jsonPath("$.preciosDistintos").value(1));
        assertThat(carta(playa)).containsExactly("CLASICA ", "Fish & chips"); // mirar no cambia nada

        seguir(playa, centro, true, false, false).andExpect(status().isNoContent());
        Plato p = en(playa, "Clásica");
        assertThat(p.getId()).isEqualTo(suya); // es el mismo plato: conserva sus ventas y su receta
        assertThat(p.getPrecio()).isEqualByComparingTo("9.00"); // sin seguir los precios, el suyo
        assertThat(p.getAlergenos()).containsExactly(Alergeno.GLUTEN);
        assertThat(p.getCategoria()).isEqualTo(CategoriaPlato.SEGUNDO);
        assertThat(p.getGrupoIds()).hasSize(1).doesNotContain(salsas); // los extras son los de aquí
        assertThat(en(playa, "Patatas").getPrecio()).isEqualByComparingTo("4.00");
        assertThat(en(playa, "Fish & chips").getOrigenId()).isNull();

        pide(HttpMethod.PUT, "/api/carta/" + clasica, enCentro, CLASICA.formatted("La clásica", "12.00", "\"GLUTEN\",\"SESAMO\"", "")).andExpect(status().isOk());
        assertThat(en(playa, "La clásica").getAlergenos()).containsExactlyInAnyOrder(Alergeno.GLUTEN, Alergeno.SESAMO);
        assertThat(en(playa, "La clásica").getPrecio()).isEqualByComparingTo("9.00");
        assertThat(en(playa, "La clásica").getGrupoIds()).isEmpty();
        assertThat(carta(pulperia)).isEmpty();

        seguir(playa, centro, true, false, true);
        assertThat(en(playa, "La clásica").getPrecio()).isEqualByComparingTo("12.00");
    }

    @Test
    void losExtras_siguenAlModelo_peroSiQuedanEsDeCadaUno() throws Exception {
        seguir(playa, centro, true, false, true);
        GrupoOpciones g = en(playa, () -> grupos.todos().getFirst());
        Long quesoAqui = g.getOpciones().getFirst().getId();
        // En la playa se acaba el queso, e intentan cambiarle el nombre y el precio.
        pide(HttpMethod.PUT, "/api/opciones/" + g.getId(), enPlaya, "{\"nombre\":\"Otra\",\"minimo\":0,\"maximo\":1,\"paraTodos\":false,\"orden\":0,\"opciones\":[{\"id\":"
                + quesoAqui + ",\"nombre\":\"X\",\"suplemento\":9,\"disponible\":false}]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.comun").value(true)).andExpect(jsonPath("$.nombre").value("Salsas"))
                .andExpect(jsonPath("$.opciones[0].nombre").value("Queso")).andExpect(jsonPath("$.opciones[0].suplemento").value(1.0)).andExpect(jsonPath("$.opciones[0].disponible").value(false));
        pide(HttpMethod.DELETE, "/api/opciones/" + g.getId(), enPlaya, null).andExpect(status().isBadRequest());

        pide(HttpMethod.PUT, "/api/opciones/" + salsas, enCentro, "{\"nombre\":\"Salsas\",\"minimo\":0,\"maximo\":2,\"paraTodos\":false,\"orden\":0,\"opciones\":[{\"id\":"
                + conQueso + ",\"nombre\":\"Queso azul\",\"suplemento\":1.5,\"disponible\":true},{\"nombre\":\"Bacon\",\"suplemento\":2,\"disponible\":true}]}").andExpect(status().isOk());
        List<Opcion> ahora = en(playa, () -> List.copyOf(grupos.todos().getFirst().getOpciones()));
        assertThat(ahora).extracting(Opcion::getNombre).containsExactly("Queso azul", "Bacon");
        assertThat(ahora.getFirst().getId()).isEqualTo(quesoAqui);
        assertThat(ahora.getFirst().isDisponible()).isFalse(); // sigue sin quedar en la playa
        assertThat(ahora.getFirst().getSuplemento()).isEqualByComparingTo("1.50");

        pide(HttpMethod.DELETE, "/api/opciones/" + salsas, enCentro, null).andExpect(status().is2xxSuccessful());
        assertThat(en(playa, () -> grupos.count())).isZero();
        assertThat(en(playa, "Clásica").getGrupoIds()).isEmpty();
    }

    @Test
    void desdeElQueSigue_soloSeCambiaLoSuyo() throws Exception {
        seguir(playa, centro, true, false, false);
        Long id = en(playa, "Clásica").getId();
        pide(HttpMethod.PUT, "/api/carta/" + id, enPlaya, "{\"nombre\":\"Otra\",\"precio\":15,\"categoria\":\"POSTRE\",\"alergenos\":[],\"accesoDirecto\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.comun").value(true)).andExpect(jsonPath("$.nombre").value("Clásica")).andExpect(jsonPath("$.precio").value(15));
        Plato p = en(playa, "Clásica");
        assertThat(p.getAlergenos()).containsExactly(Alergeno.GLUTEN);
        assertThat(p.getAccesoDirecto()).isTrue();
        assertThat(en(centro, "Clásica").getPrecio()).isEqualByComparingTo("10.00"); // al modelo no le llega nada
        pide(HttpMethod.DELETE, "/api/carta/" + id, enPlaya, null).andExpect(status().isBadRequest());
        // Con los precios del modelo, tampoco el precio.
        seguir(playa, centro, true, false, true);
        pide(HttpMethod.PUT, "/api/carta/" + id, enPlaya, "{\"nombre\":\"Clásica\",\"precio\":15,\"categoria\":\"SEGUNDO\"}").andExpect(jsonPath("$.precio").value(10.0));
        // Un plato propio se crea y se borra como siempre.
        String propio = pide(HttpMethod.POST, "/api/carta", enPlaya, "{\"nombre\":\"Fish\",\"precio\":9,\"categoria\":\"SEGUNDO\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(carta(centro)).doesNotContain("Fish");
        pide(HttpMethod.DELETE, "/api/carta/" + JsonPath.read(propio, "$.id"), enPlaya, null).andExpect(status().is2xxSuccessful());
    }

    @Test
    void borradoEnElModelo_seVaDelOtro_oSoloDejaDeVenderseSiYaSeVendio() throws Exception {
        seguir(playa, centro, true, false, true);
        contar(playa, "8", "20");
        vender(playa, enPlaya, en(playa, "Clásica").getId(), 1);
        for (String nombre : List.of("Clásica", "Patatas"))
            pide(HttpMethod.DELETE, "/api/carta/" + en(centro, nombre).getId(), enCentro, null).andExpect(status().is2xxSuccessful());
        assertThat(carta(playa)).containsExactly("Clásica");
        Plato p = en(playa, "Clásica");
        assertThat(p.getDisponible()).isFalse();
        assertThat(p.getRacionesHabituales()).isNull(); // o volvería solo mañana
        assertThat(p.getOrigenId()).isNull();
    }

    @Test
    void elDiseno_seIgualaSinTocarElNombreNiElContacto() throws Exception {
        String marca = "{\"nombre\":\"%s\",\"color\":\"%s\",\"logoUrl\":%s,\"diseno\":{\"tema\":\"%s\",\"telefono\":\"%s\",\"portadaUrl\":%s}}";
        String logo = "\"/uploads/" + centro.getId() + "/logos/l.png\"", portada = "\"/uploads/" + centro.getId() + "/portadas/p.jpg\"";
        pide(HttpMethod.PATCH, "/api/config/marca", enPlaya, marca.formatted("Playa", "#111111", "null", "MARINO", "981000002", "null")).andExpect(status().isOk());
        seguir(playa, centro, false, true, true).andExpect(status().isNoContent());
        assertThat(carta(playa)).isEmpty(); // solo el diseño
        pide(HttpMethod.PATCH, "/api/config/marca", enCentro, marca.formatted("Centro", "#AA2222", logo, "NOCHE", "981000001", portada)).andExpect(status().isOk());

        pide(HttpMethod.GET, "/api/config/marca", enPlaya, null).andExpect(jsonPath("$.nombre").value("Playa")).andExpect(jsonPath("$.color").value("#AA2222"))
                .andExpect(jsonPath("$.diseno.tema").value("NOCHE")).andExpect(jsonPath("$.diseno.telefono").value("981000002"));
        // Desde la playa se cambian el teléfono y el nombre, pero no los colores.
        pide(HttpMethod.PATCH, "/api/config/marca", enPlaya, marca.formatted("La Playa", "#00FF00", logo, "CLASICO", "981000003", portada)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("La Playa")).andExpect(jsonPath("$.color").value("#AA2222")).andExpect(jsonPath("$.diseno.telefono").value("981000003")).andExpect(jsonPath("$.diseno.tema").value("NOCHE"));
        // Al soltarse se queda con lo que tenía y puede cambiarlo, también con las fotos heredadas.
        seguir(playa, null, false, false, false).andExpect(status().isNoContent());
        pide(HttpMethod.PATCH, "/api/config/marca", enPlaya, marca.formatted("La Playa", "#00FF00", logo, "NOCHE", "981000003", portada)).andExpect(status().isOk()).andExpect(jsonPath("$.color").value("#00FF00"));
        // Pero no puede poner una de otro local que no tuviera.
        pide(HttpMethod.PATCH, "/api/config/marca", enPlaya, marca.formatted("La Playa", "#00FF00", "\"/uploads/" + centro.getId() + "/logos/otro.png\"", "NOCHE", "981000003", portada)).andExpect(status().isBadRequest());
    }

    @Test
    void lasSecciones_sonLasDelModeloConLosPropiosDondeSePongan() throws Exception {
        Long patatas = en(centro, "Patatas").getId();
        en(playa, () -> platos.save(plato("Fish", CategoriaPlato.SEGUNDO, "13.00").build()));
        String marca = "{\"nombre\":\"%s\",\"carta\":{\"nombreSugerencias\":\"%s\",\"secciones\":[%s]}}", seccion = "{\"id\":\"%s\",\"nombre\":\"%s\",\"platoIds\":[%s]}";
        pide(HttpMethod.PATCH, "/api/config/marca", enCentro, marca.formatted("Centro", "Hoy", seccion.formatted("burgers", "Las burgers", clasica) + "," + seccion.formatted("picar", "Para picar", patatas))).andExpect(status().isOk());
        seguir(playa, centro, true, false, true);
        Long suClasica = en(playa, "Clásica").getId(), fish = en(playa, "Fish").getId();
        pide(HttpMethod.GET, "/api/config/marca", enPlaya, null).andExpect(jsonPath("$.carta.secciones[0].nombre").value("Las burgers"))
                .andExpect(jsonPath("$.carta.secciones[0].platoIds[0]").value(suClasica.intValue())).andExpect(jsonPath("$.carta.nombreSugerencias").doesNotExist());

        // La playa coloca su plato propio; cambiarle el nombre a la sección no vale.
        pide(HttpMethod.PATCH, "/api/config/marca", enPlaya, marca.formatted("Playa", "Del mar", seccion.formatted("burgers", "Otra cosa", suClasica + "," + fish))).andExpect(status().isOk())
                .andExpect(jsonPath("$.carta.secciones.length()").value(2)).andExpect(jsonPath("$.carta.secciones[0].nombre").value("Las burgers"))
                .andExpect(jsonPath("$.carta.secciones[0].platoIds.length()").value(2)).andExpect(jsonPath("$.carta.nombreSugerencias").value("Del mar"));
        pide(HttpMethod.PATCH, "/api/config/marca", enCentro, marca.formatted("Centro", "Hoy", seccion.formatted("burgers", "Burgers de siempre", clasica))).andExpect(status().isOk());
        pide(HttpMethod.GET, "/api/config/marca", enPlaya, null).andExpect(jsonPath("$.carta.secciones.length()").value(1)).andExpect(jsonPath("$.carta.secciones[0].nombre").value("Burgers de siempre"))
                .andExpect(jsonPath("$.carta.secciones[0].platoIds[1]").value(fish.intValue())).andExpect(jsonPath("$.carta.nombreSugerencias").value("Del mar"));
    }

    // ── Quién puede ─────────────────────────────────────────────

    @Test
    void soloElDueno_soloSusLocales_ySinCadenas() throws Exception {
        pide(HttpMethod.PUT, "/api/propietario/locales/" + playa.getId() + "/modelo", enPlaya, "{\"modeloId\":1,\"carta\":true,\"diseno\":true,\"precios\":true}").andExpect(status().isForbidden());
        seguir(playa, ajeno, true, true, true).andExpect(status().isNotFound());
        seguir(ajeno, centro, true, true, true).andExpect(status().isNotFound());
        pide(HttpMethod.GET, "/api/propietario/locales/" + playa.getId() + "/modelo?modeloId=" + ajeno.getId(), dueno, null).andExpect(status().isNotFound());
        seguir(playa, playa, true, true, true).andExpect(status().isBadRequest());
        seguir(playa, centro, true, true, true).andExpect(status().isNoContent());
        pide(HttpMethod.GET, "/api/propietario", dueno, null).andExpect(jsonPath("$.locales[?(@.id == " + playa.getId() + ")].modeloId").value(centro.getId().intValue()));
        seguir(pulperia, playa, true, true, true).andExpect(status().isBadRequest()); // ya sigue a otro
        seguir(centro, pulperia, true, true, true).andExpect(status().isBadRequest()); // ya le siguen
        pide(HttpMethod.GET, "/api/config/modelo", enPlaya, null).andExpect(jsonPath("$.modelo").value("Centro")).andExpect(jsonPath("$.precios").value(true));
        pide(HttpMethod.GET, "/api/config/modelo", enCentro, null).andExpect(jsonPath("$.modelo").doesNotExist()).andExpect(jsonPath("$.seguidores[0]").value("Playa"));
    }

    @Test
    void alCambiarDeDueno_dejaDeSeguir_ySeQuedaConSuCarta() throws Exception {
        seguir(playa, centro, true, true, true);
        pide(HttpMethod.PATCH, "/api/plataforma/restaurantes/" + centro.getId() + "/propietario", jwtService.generarTokenPlataforma("op"), "{\"propietarioId\":" + bea.getId() + "}").andExpect(status().isOk());
        assertThat(restaurantes.findById(playa.getId()).orElseThrow().getModeloId()).isNull();
        pide(HttpMethod.PUT, "/api/carta/" + clasica, enCentro, CLASICA.formatted("De Bea", "1.00", "", "")).andExpect(status().isOk());
        servicio.repasar();
        assertThat(carta(playa)).containsExactly("Clásica", "Patatas");
        assertThat(en(playa, "Clásica").getOrigenId()).isNull();
        // Y ya es suya del todo.
        pide(HttpMethod.PUT, "/api/carta/" + en(playa, "Clásica").getId(), enPlaya, CLASICA.formatted("Mi clásica", "9.00", "", "")).andExpect(jsonPath("$.nombre").value("Mi clásica"));
    }
}
