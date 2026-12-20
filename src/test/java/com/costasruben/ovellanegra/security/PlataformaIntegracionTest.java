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
        TenantContext.set(r.getId());
        try {
            tx.executeWithoutResult(st -> {
                empleadoRepository.deleteAll();
                dispositivoRepository.deleteAll();
                zonaRepository.deleteAll();
            });
        } finally {
            TenantContext.clear();
        }
        restauranteRepository.deleteById(r.getId());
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
}
