package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * El panel de plataforma con toda la cadena de filtros contra la BD (MySQL local):
 * quién puede entrar, y que suspender o revocar corta los tokens ya emitidos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PlataformaIntegracionTest {

    private static final String PASSWORD = "clave-de-test-plataforma";

    @DynamicPropertySource
    static void credenciales(DynamicPropertyRegistry registry) {
        registry.add("plataforma.usuario", () -> "operador-test");
        registry.add("plataforma.password-hash", () -> new BCryptPasswordEncoder(4).encode(PASSWORD));
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;
    @Autowired private RestauranteRepository restauranteRepository;
    @Autowired private EmpleadoRepository empleadoRepository;
    @Autowired private DispositivoRepository dispositivoRepository;
    @Autowired private ZonaRepository zonaRepository;
    @Autowired private MesaRepository mesaRepository;
    @Autowired private PlatoRepository platoRepository;
    @Autowired private ContactoRestauranteRepository contactoRepository;
    @Autowired private AccesoSoporteRepository accesoRepository;

    private Restaurante r;
    private String plataforma, admin, empleado;
    private Long dispositivoId;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String token, String cuerpo) {
        if (token != null) b.header("Authorization", "Bearer " + token);
        return cuerpo == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    private static String leer(MvcResult res, String ruta) throws Exception {
        return JsonPath.read(res.getResponse().getContentAsString(), ruta).toString();
    }

    @BeforeEach
    void preparar() throws Exception {
        plataforma = leer(mockMvc.perform(json(post("/api/plataforma/login"), null,
                        "{\"usuario\":\"operador-test\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn(), "$.token");

        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        r = restauranteRepository.save(new Restaurante("Test", "test-plat-" + sufijo, "TP" + sufijo,
                passwordEncoder.encode("9999"), true));
        admin = jwtService.generarToken(r.getCodigo(), r.getId());

        MvcResult reg = mockMvc.perform(json(post("/api/auth/dispositivo"), null,
                        "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"9999\",\"nombre\":\"Barra\",\"tipo\":\"TPV\"}"))
                .andExpect(status().isCreated()).andReturn();
        String dispositivo = leer(reg, "$.token");
        dispositivoId = Long.valueOf(leer(reg, "$.dispositivo.id"));
        Long eid = Long.valueOf(leer(mockMvc.perform(json(post("/api/empleados"), admin,
                        "{\"nombre\":\"Ana\",\"rol\":\"CAMARERO\",\"pin\":\"1234\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.id"));
        empleado = leer(mockMvc.perform(json(post("/api/auth/empleado"), dispositivo,
                        "{\"empleadoId\":" + eid + ",\"pin\":\"1234\"}"))
                .andExpect(status().isOk()).andReturn(), "$.token");
    }

    @AfterEach
    void limpiar() {
        borrar(r.getId());
    }

    private void borrar(Long id) {
        TenantContext.set(id);
        try {
            tx.executeWithoutResult(st -> {
                empleadoRepository.deleteAll();
                dispositivoRepository.deleteAll();
                contactoRepository.deleteAll();
                accesoRepository.deleteAll();
                platoRepository.deleteAll();
                mesaRepository.deleteAll();
                zonaRepository.deleteAll();
            });
        } finally {
            TenantContext.clear();
        }
        restauranteRepository.deleteById(id);
    }

    @Test
    void cadaTokenSoloEntraEnLoSuyo() throws Exception {
        mockMvc.perform(json(get("/api/plataforma/restaurantes"), admin, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/plataforma/restaurantes"), empleado, null)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/plataforma/restaurantes")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(get("/api/mesas"), plataforma, null)).andExpect(status().isForbidden());
    }

    @Test
    void loginDePlataforma_conPasswordMala_devuelve401() throws Exception {
        mockMvc.perform(json(post("/api/plataforma/login"), null, "{\"usuario\":\"operador-test\",\"password\":\"otra\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listadoYDetalle_muestranElUso() throws Exception {
        mockMvc.perform(json(get("/api/plataforma/restaurantes/" + r.getId()), plataforma, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurante.dispositivosActivos").value(1))
                .andExpect(jsonPath("$.restaurante.empleadosActivos").value(1))
                .andExpect(jsonPath("$.dispositivos[0].serie").value("TPV1"));
        mockMvc.perform(json(get("/api/plataforma/restaurantes"), plataforma, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + r.getId() + ")].codigo").value(r.getCodigo()));
    }

    @Test
    void suspender_cortaLosTokensYaEmitidosYLaCarta_yReactivarLosDevuelve() throws Exception {
        mockMvc.perform(json(get("/api/mesas"), empleado, null)).andExpect(status().isOk());

        mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + r.getId() + "/suspension"), plataforma,
                        "{\"motivo\":\"Impago\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(false));
        mockMvc.perform(json(get("/api/mesas"), empleado, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("RESTAURANTE_SUSPENDIDO"));
        mockMvc.perform(json(get("/api/config/modules"), admin, null)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/public/" + r.getSlug() + "/carta")).andExpect(status().isNotFound());

        mockMvc.perform(json(delete("/api/plataforma/restaurantes/" + r.getId() + "/suspension"), plataforma, null))
                .andExpect(status().isOk());
        mockMvc.perform(json(get("/api/mesas"), empleado, null)).andExpect(status().isOk());
        mockMvc.perform(get("/api/public/" + r.getSlug() + "/carta")).andExpect(status().isOk());
    }

    @Test
    void revocarDispositivo_echaASusEmpleados() throws Exception {
        mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + r.getId() + "/dispositivos/" + dispositivoId)
                        .param("activo", "false"), plataforma, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activo").value(false));
        mockMvc.perform(json(get("/api/mesas"), empleado, null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("DISPOSITIVO_REVOCADO"));
        // El token de backoffice (ADMIN) no depende de ningún dispositivo.
        mockMvc.perform(json(get("/api/mesas"), admin, null)).andExpect(status().isOk());
    }

    @Test
    void restablecerPin_elViejoDejaDeValerYElNuevoEntra() throws Exception {
        String pin = leer(mockMvc.perform(json(post("/api/plataforma/restaurantes/" + r.getId() + "/pin"), plataforma, null))
                .andExpect(status().isOk()).andReturn(), "$.pin");
        mockMvc.perform(json(post("/api/auth/login"), null, "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"9999\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/auth/login"), null, "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"" + pin + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void losModulosLosCambiaSoloLaPlataforma() throws Exception {
        mockMvc.perform(json(patch("/api/config/modules"), admin, "{\"inventario\":false}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + r.getId() + "/modulos"), plataforma, "{\"inventario\":false}"))
                .andExpect(status().isOk());
        mockMvc.perform(json(get("/api/config/modules"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventario").value(false));
    }

    private String ruta(String resto) { return "/api/plataforma/restaurantes/" + r.getId() + resto; }

    private void entraCon(String pin, int estado) throws Exception {
        mockMvc.perform(json(post("/api/auth/login"), null, "{\"codigo\":\"" + r.getCodigo() + "\",\"pin\":\"" + pin + "\"}"))
                .andExpect(status().is(estado));
    }

    @Test
    void elPinSePuedeElegir_yElDuenoCambiaElSuyoConElActual() throws Exception {
        mockMvc.perform(json(post(ruta("/pin")), plataforma, "{\"pin\":\"12\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(post(ruta("/pin")), plataforma, "{\"pin\":\"2468\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pin").value("2468"));
        entraCon("9999", 401);
        entraCon("2468", 200);

        mockMvc.perform(json(patch("/api/config/pin"), empleado, "{\"actual\":\"2468\",\"nuevo\":\"1357\"}")).andExpect(status().isForbidden());
        mockMvc.perform(json(patch("/api/config/pin"), admin, "{\"actual\":\"0000\",\"nuevo\":\"1357\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("El PIN actual no es correcto."));
        mockMvc.perform(json(patch("/api/config/pin"), admin, "{\"actual\":\"2468\",\"nuevo\":\"135\"}")).andExpect(status().isBadRequest());
        entraCon("2468", 200);
        mockMvc.perform(json(patch("/api/config/pin"), admin, "{\"actual\":\"2468\",\"nuevo\":\"1357\"}")).andExpect(status().isNoContent());
        entraCon("2468", 401);
        entraCon("1357", 200);
    }

    @Test
    void contactos_sonDeCadaRestauranteYSoloDeLaPlataforma() throws Exception {
        String id = leer(mockMvc.perform(json(post(ruta("/contactos")), plataforma,
                        "{\"nombre\":\" Marta \",\"cargo\":\"Gerente\",\"correo\":\"marta@example.com\",\"telefono\":\"\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.nombre").value("Marta")).andReturn(), "$.id");
        mockMvc.perform(json(get(ruta("")), plataforma, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.contactos.length()").value(1)).andExpect(jsonPath("$.contactos[0].telefono").isEmpty());
        mockMvc.perform(json(put(ruta("/contactos/" + id)), plataforma, "{\"nombre\":\"Marta\",\"notas\":\"Llamar por la tarde\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cargo").isEmpty()).andExpect(jsonPath("$.notas").value("Llamar por la tarde"));

        mockMvc.perform(json(post(ruta("/contactos")), plataforma, "{\"nombre\":\"\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(post(ruta("/contactos")), plataforma, "{\"nombre\":\"X\",\"correo\":\"no-es-un-correo\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(json(post(ruta("/contactos")), admin, "{\"nombre\":\"X\"}")).andExpect(status().isForbidden());

        // Desde la ficha de otro restaurante, ese contacto no existe.
        Restaurante otro = restauranteRepository.save(new Restaurante("Otro", "otro-" + r.getSlug(), "O" + r.getCodigo(), "x", false));
        try {
            mockMvc.perform(json(delete("/api/plataforma/restaurantes/" + otro.getId() + "/contactos/" + id), plataforma, null)).andExpect(status().isNotFound());
            mockMvc.perform(json(put("/api/plataforma/restaurantes/" + otro.getId() + "/contactos/" + id), plataforma, "{\"nombre\":\"Y\"}")).andExpect(status().isNotFound());
        } finally {
            borrar(otro.getId());
        }
        mockMvc.perform(json(delete(ruta("/contactos/" + id)), plataforma, null)).andExpect(status().isNoContent());
        mockMvc.perform(json(get(ruta("")), plataforma, null)).andExpect(jsonPath("$.contactos.length()").value(0));
    }

    @Test
    void soporte_entraConUnCodigoDeUnSoloUso_yElDuenoLoVe() throws Exception {
        mockMvc.perform(json(post(ruta("/acceso")), admin, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/config/accesos"), admin, null)).andExpect(jsonPath("$.length()").value(0));

        String canje = "{\"codigo\":\"" + leer(mockMvc.perform(json(post(ruta("/acceso")), plataforma, null)).andExpect(status().isOk()).andReturn(), "$.codigo") + "\"}";
        String soporte = leer(mockMvc.perform(json(post("/api/auth/soporte"), null, canje))
                .andExpect(status().isOk()).andExpect(jsonPath("$.slug").value(r.getSlug())).andReturn(), "$.token");
        mockMvc.perform(json(post("/api/auth/soporte"), null, canje)).andExpect(status().isUnauthorized());

        mockMvc.perform(json(get("/api/config/accesos"), soporte, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].usuario").value("operador-test"));
        mockMvc.perform(json(get("/api/config/accesos"), empleado, null)).andExpect(status().isForbidden());
        mockMvc.perform(json(get("/api/plataforma/restaurantes"), soporte, null)).andExpect(status().isForbidden());
        java.time.Duration vida = java.time.Duration.between(java.time.Instant.now(), jwtService.validar(soporte).getExpiration().toInstant());
        org.assertj.core.api.Assertions.assertThat(vida).isBetween(java.time.Duration.ofMinutes(58), java.time.Duration.ofMinutes(60));
    }

    @Test
    void demo_naceConCartaYMesas_ySinPoderFacturarEnVerifactu() throws Exception {
        String s = r.getSlug() + "-demo";
        String alta = "{\"nombre\":\"Demo\",\"slug\":\"" + s + "\",\"codigo\":\"D" + r.getCodigo() + "\",\"pin\":\"1234\",\"inventarioHabilitado\":false,\"demo\":true";
        mockMvc.perform(json(post("/api/plataforma/restaurantes"), plataforma, alta + ",\"nif\":\"B12345674\"}")).andExpect(status().isBadRequest());
        MvcResult res = mockMvc.perform(json(post("/api/plataforma/restaurantes"), plataforma, alta + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.demo").value(true)).andReturn();
        Long id = Long.valueOf(leer(res, "$.id"));
        try {
            String dueno = jwtService.generarToken("D" + r.getCodigo(), id);
            mockMvc.perform(json(get("/api/zonas"), dueno, null)).andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].mesas.length()").value(8)).andExpect(jsonPath("$[1].mesas.length()").value(4));
            mockMvc.perform(json(get("/api/carta/admin/todas"), dueno, null)).andExpect(jsonPath("$.length()").value(16));
            mockMvc.perform(json(get("/api/config/fiscal"), dueno, null)).andExpect(jsonPath("$.demo").value(true)).andExpect(jsonPath("$.nif").isEmpty());
            mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + id + "/fiscal"), plataforma,
                    "{\"nif\":\"B12345674\",\"razonSocial\":\"Demo SL\",\"domicilio\":\"Rúa 1\"}")).andExpect(status().isBadRequest());
        } finally {
            borrar(id);
        }
        // El de siempre no lleva nada de ejemplo.
        mockMvc.perform(json(get("/api/carta/admin/todas"), admin, null)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void dosLocalesConElMismoNif_noRepitenNumeracion() throws Exception {
        int dni = 10_000_000 + new java.util.Random().nextInt(80_000_000);
        String fiscal = "{\"nif\":\"" + dni + "TRWAGMYFPDXBNJZSQVHLCKE".charAt(dni % 23) + "\",\"razonSocial\":\"Dos SL\",\"domicilio\":\"Rúa 1\"}";
        mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + r.getId() + "/fiscal"), plataforma, fiscal)).andExpect(status().isOk());

        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        Restaurante otro = restauranteRepository.save(new Restaurante("Dos", "test-dos-" + sufijo, "TD" + sufijo, passwordEncoder.encode("9999"), false));
        try {
            String ruta = "/api/plataforma/restaurantes/" + otro.getId();
            MvcResult viejo = registrar(otro);
            String equipo = ruta + "/dispositivos/" + leer(viejo, "$.dispositivo.id") + "?activo=";

            // Ya tiene un TPV1 como el del primero: hasta darlo de baja no se puede compartir el NIF.
            mockMvc.perform(json(patch(ruta + "/fiscal"), plataforma, fiscal)).andExpect(status().isBadRequest());
            mockMvc.perform(json(patch(equipo + "false"), plataforma, null)).andExpect(status().isOk());
            mockMvc.perform(json(patch(ruta + "/fiscal"), plataforma, fiscal)).andExpect(status().isOk());
            mockMvc.perform(json(patch(equipo + "true"), plataforma, null)).andExpect(status().isBadRequest());

            MvcResult nuevo = registrar(otro);
            org.assertj.core.api.Assertions.assertThat(leer(nuevo, "$.dispositivo.serie")).isEqualTo("L" + otro.getId() + "TPV2");
            String eid = leer(mockMvc.perform(json(post("/api/empleados"), jwtService.generarToken(otro.getCodigo(), otro.getId()),
                    "{\"nombre\":\"Leo\",\"rol\":\"CAMARERO\",\"pin\":\"1234\"}")).andExpect(status().isCreated()).andReturn(), "$.id");
            String leo = leer(mockMvc.perform(json(post("/api/auth/empleado"), leer(nuevo, "$.token"), "{\"empleadoId\":" + eid + ",\"pin\":\"1234\"}"))
                    .andExpect(status().isOk()).andReturn(), "$.token");
            mockMvc.perform(json(post("/api/mesas/barra"), leo, null)).andExpect(jsonPath("$.numero").value(9002)); // el prefijo no cuenta
            // El primero sigue como estaba, también si se corrige su domicilio.
            mockMvc.perform(json(patch("/api/plataforma/restaurantes/" + r.getId() + "/fiscal"), plataforma, fiscal)).andExpect(status().isOk());
            org.assertj.core.api.Assertions.assertThat(leer(registrar(r), "$.dispositivo.serie")).isEqualTo("TPV2");
        } finally {
            borrar(otro.getId());
        }
    }

    private MvcResult registrar(Restaurante de) throws Exception {
        return mockMvc.perform(json(post("/api/auth/dispositivo"), null,
                        "{\"codigo\":\"" + de.getCodigo() + "\",\"pin\":\"9999\",\"nombre\":\"Otro\",\"tipo\":\"TPV\"}"))
                .andExpect(status().isCreated()).andReturn();
    }
}
