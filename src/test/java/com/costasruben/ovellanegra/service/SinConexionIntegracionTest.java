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

/** Lo que un TPV o una pantalla de cocina hizo sin conexión y sube después, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class SinConexionIntegracionTest {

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
    @Autowired private LineaAnuladaRepository anuladas;
    @Autowired private MenuPlatoRepository menuPlatos;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;
    @Autowired private SerieTicketRepository series;

    private Restaurante r;
    private String admin, camarero, encargado;
    private Long cinco, ocho, codillo, caldo, cana;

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
        Restaurante nuevo = new Restaurante("Test", "test-sc-" + sufijo, "SC" + sufijo, passwordEncoder.encode("9999"), false);
        nuevo.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        r = restaurantes.save(nuevo);
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        cinco = mesa(5);
        ocho = mesa(8);
        codillo = plato("Codillo", "16.00", CategoriaPlato.SEGUNDO);
        caldo = plato("Caldo", "6.50", CategoriaPlato.PRIMERO);
        cana = enRestaurante(() -> platos.save(Plato.builder().nombre("Caña").precio(new BigDecimal("2.00")).categoria(CategoriaPlato.BEBIDA)
                .responsable(Responsable.BARRA).build()).getId());
        String dispositivo = lee(pide(post("/api/auth/dispositivo"), null,
                "{'codigo':'" + r.getCodigo() + "','pin':'9999','nombre':'Barra','tipo':'TPV'}"), "$.token");
        long ana = id(pide(post("/api/empleados"), admin, "{'nombre':'Ana','rol':'CAMARERO','pin':'1234'}"), "$.id");
        camarero = lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + ana + ",'pin':'1234'}"), "$.token");
        long xose = id(pide(post("/api/empleados"), admin, "{'nombre':'Xosé','rol':'ENCARGADO','pin':'5678'}"), "$.id");
        encargado = lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + xose + ",'pin':'5678'}"), "$.token");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            registros.deleteAll();
            pedidos.deleteAll();
            pagoLineas.deleteAll();
            tickets.deleteAll();
            anuladas.deleteAll();
            comandas.deleteAll();
            menuPlatos.deleteAll();
            mesas.deleteAll();
            platos.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            series.deleteAll();
            return null;
        });
        restaurantes.delete(r);
    }

    private static String linea(Long plato, int cantidad, String clave) { return "{'platoId':" + plato + ",'cantidad':" + cantidad + ",'clave':'" + clave + "'}"; }

    /** Una comanda tomada sin conexión hace 20 minutos, con los segundos esperando. */
    private ResultActions comanda(Long mesa, String... lineas) throws Exception {
        return pide(post("/api/comandas"), camarero, "{'mesaId':" + mesa + ",'creadaSinConexion':true,'fechaHoraCliente':'" + java.time.LocalDateTime.now().minusMinutes(20).withNano(0) + "',"
                + "'cursosEnEspera':['SEGUNDO','POSTRE'],'lineas':[" + String.join(",", lineas) + "]}").andExpect(status().isCreated());
    }

    private ResultActions avanzar(String token, String... cambios) throws Exception {
        return pide(post("/api/comandas/avances"), token, "{'hora':'2026-12-22T14:20:00','cambios':[" + String.join(",", cambios) + "]}");
    }

    private static String cambio(String clave, String accion) { return "{'clave':'" + clave + "','accion':'" + accion + "'}"; }

    private ResultActions pagar(int mesa, String importe) throws Exception {
        pide(post("/api/cobro/ticket/" + mesa), camarero, null).andExpect(status().isOk());
        return pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':" + mesa + ",'metodoPago':'EFECTIVO','importe':" + importe + "}").andExpect(status().isOk());
    }

    private static String de(String clave, String campo) { return "$[0].lineas[?(@.clave=='" + clave + "')]." + campo; }

    @Test
    void loQueEsperaba_sigueEsperando_yCocinaAvanzaPorClave() throws Exception {
        comanda(cinco, linea(caldo, 1, "a-1"), linea(codillo, 2, "a-2"), linea(cana, 1, "a-3"))
                .andExpect(jsonPath("$.lineas[?(@.clave=='a-1')].retenida").value(false))
                .andExpect(jsonPath("$.lineas[?(@.clave=='a-2')].retenida").value(true))
                .andExpect(jsonPath("$.lineas[?(@.clave=='a-3')].retenida").value(false));

        avanzar(camarero, cambio("a-1", "EMPEZAR"), cambio("a-1", "LISTA"), cambio("a-1", "SERVIR"), cambio("a-2", "MARCHAR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath(de("a-1", "estado")).value("LISTA")).andExpect(jsonPath(de("a-1", "entregada")).value(true))
                .andExpect(jsonPath(de("a-2", "retenida")).value(false)).andExpect(jsonPath(de("a-2", "horaMarcha")).value("2026-12-22T14:20:00"));
        // Repetido, o llegando tarde y desordenado, no estropea nada: nada vuelve atrás.
        avanzar(camarero, cambio("a-1", "EMPEZAR"), cambio("a-1", "LISTA"), cambio("a-1", "RECUPERAR"), cambio("a-2", "MARCHAR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        // Lo que cocina termina es que había marchado, aunque ese aviso se haya perdido.
        comanda(ocho, linea(codillo, 1, "b-1"));
        avanzar(camarero, cambio("b-1", "LISTA")).andExpect(jsonPath(de("b-1", "retenida")).value(false)).andExpect(jsonPath("$[0].estado").value("LISTA"));
        avanzar(camarero, cambio("b-1", "RECUPERAR")).andExpect(jsonPath(de("b-1", "estado")).value("EN_PREPARACION"));
    }

    @Test
    void valeElIdParaLoQueNoTieneClave_yLoDesconocidoSeSalta() throws Exception {
        long id = id(pide(post("/api/comandas"), camarero, "{'mesaId':" + cinco + ",'lineas':[{'platoId':" + caldo + ",'cantidad':1}]}"), "$.lineas[0].id");
        avanzar(camarero, cambio("no-existe", "LISTA"), "{'lineaId':999999999,'accion':'LISTA'}", "{'lineaId':" + id + ",'accion':'LISTA'}").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].lineas[0].estado").value("LISTA"));
        avanzar(camarero).andExpect(status().isBadRequest());
        pide(post("/api/comandas/avances"), camarero, "{'cambios':[{'clave':'x'}]}").andExpect(status().isBadRequest());
    }

    @Test
    void unMenuYSusPlatosTienenClavePropia() throws Exception {
        long menu = id(pide(post("/api/menus"), admin, "{'nombre':'Menú','precio':14,'disponible':true,'platos':[{'platoId':" + caldo
                + ",'parte':'PRIMERO','suplemento':0},{'platoId':" + codillo + ",'parte':'SEGUNDO','suplemento':0}]}"), "$.id");
        comanda(cinco, "{'platoId':" + menu + ",'cantidad':2,'clave':'m','menu':[{'parte':'PRIMERO','platoId':" + caldo + "},{'parte':'SEGUNDO','platoId':" + codillo + "}]}")
                .andExpect(jsonPath("$.lineas[*].clave", org.hamcrest.Matchers.contains("m#1", "m#1.PRIMERO", "m#1.SEGUNDO", "m#2", "m#2.PRIMERO", "m#2.SEGUNDO")))
                .andExpect(jsonPath("$.lineas[?(@.clave=='m#2.SEGUNDO')].retenida").value(true));
        // Se anula entero, por la clave del menú.
        avanzar(camarero, cambio("m#1", "ANULAR")).andExpect(jsonPath("$[0].lineas.length()").value(3));
    }

    @Test
    void anular_loNoEmpezadoCualquiera_loEmpezadoElEncargado_yLoQueYaNoEstaSeSalta() throws Exception {
        comanda(cinco, linea(caldo, 3, "c-1"), linea(codillo, 1, "c-2"));
        avanzar(camarero, "{'clave':'c-1','accion':'ANULAR','cantidad':1}").andExpect(status().isOk()).andExpect(jsonPath(de("c-1", "cantidad")).value(2));
        avanzar(camarero, cambio("c-1", "EMPEZAR"));
        avanzar(camarero, cambio("c-1", "ANULAR")).andExpect(status().isForbidden());
        avanzar(encargado, cambio("c-1", "ANULAR")).andExpect(status().isBadRequest()); // falta el motivo
        avanzar(encargado, "{'clave':'c-1','accion':'ANULAR','cantidad':9,'motivo':'Se fueron'}").andExpect(status().isOk());
        avanzar(encargado, "{'clave':'c-1','accion':'ANULAR','motivo':'Otra vez'}").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        // La última libera la mesa.
        avanzar(camarero, cambio("c-2", "ANULAR")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        assertThat(enRestaurante(() -> mesas.findById(cinco).orElseThrow().getEstado())).isEqualTo(EstadoMesa.LIBRE);
    }

    @Test
    void loQueLlegaDespuesDeCobrar_noTocaNada_ySeSabeLoPagadoDeCadaMesa() throws Exception {
        comanda(cinco, linea(caldo, 2, "d-1"));
        comanda(ocho, linea(caldo, 1, "d-2"));
        pide(get("/api/cobro/abiertos"), camarero, null).andExpect(jsonPath("$.length()").value(0));
        pagar(5, "5");
        pide(get("/api/cobro/abiertos"), camarero, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].mesaId").value(cinco)).andExpect(jsonPath("$[0].pagado").value(5));
        pagar(5, "8");
        pide(get("/api/cobro/abiertos"), camarero, null).andExpect(jsonPath("$.length()").value(0));
        avanzar(camarero, cambio("d-1", "LISTA"), cambio("d-1", "ANULAR")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void ventaRapidaCobradaSinConexion_sigueEnCocinaHastaQueSeRecoge() throws Exception {
        long barra = id(pide(post("/api/mesas/barra"), camarero, null), "$.id");
        int numero = lee(pide(get("/api/mesas/" + barra), camarero, null), "$.numero");
        comanda(barra, linea(caldo, 1, "e-1"), linea(cana, 1, "e-2"));
        pide(post("/api/cobro/ticket/" + numero), camarero, null).andExpect(status().isOk());
        pide(post("/api/cobro/pagar"), camarero, "{'mesaNumero':" + numero + ",'metodoPago':'EFECTIVO','importe':8.5,'fechaHoraCliente':'" + java.time.LocalDateTime.now().minusMinutes(5).withNano(0) + "'}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.pagado").value(true));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$[0].porRecoger").value(true));
        avanzar(camarero, cambio("e-1", "LISTA"), cambio("e-1", "SERVIR")).andExpect(jsonPath("$[0].porRecoger").value(false));
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void otroRestaurante_noTocaEstasLineas() throws Exception {
        comanda(cinco, linea(caldo, 1, "f-1"));
        Restaurante otro = restaurantes.save(new Restaurante("Otro", "test-sc2-" + r.getId(), "SD" + r.getId(), "x", false));
        try {
            String ajeno = jwtService.generarToken(otro.getCodigo(), otro.getId());
            avanzar(ajeno, cambio("f-1", "LISTA")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
            pide(get("/api/cobro/abiertos"), ajeno, null).andExpect(jsonPath("$.length()").value(0));
        } finally {
            restaurantes.delete(otro);
        }
        pide(get("/api/comandas/activas"), camarero, null).andExpect(jsonPath("$[0].lineas[0].estado").value("PENDIENTE"));
    }
}
