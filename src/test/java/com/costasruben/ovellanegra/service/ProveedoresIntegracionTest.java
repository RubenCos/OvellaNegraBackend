package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Restaurante;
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
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Proveedores y entradas de mercancía, contra la BD (MySQL local). */
@SpringBootTest
@AutoConfigureMockMvc
class ProveedoresIntegracionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private InventarioRepository inventario;
    @Autowired private ProveedorRepository proveedores;
    @Autowired private EmpleadoRepository empleados;
    @Autowired private DispositivoRepository dispositivos;

    private Restaurante r;
    private String admin, camarero;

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

    @BeforeEach
    void preparar() throws Exception {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        r = restaurantes.save(new Restaurante("Test", "test-pv-" + sufijo, "PV" + sufijo, passwordEncoder.encode("9999"), true));
        admin = jwtService.generarToken(r.getCodigo(), r.getId());
        String dispositivo = lee(pide(post("/api/auth/dispositivo"), null,
                "{'codigo':'" + r.getCodigo() + "','pin':'9999','nombre':'Barra','tipo':'TPV'}"), "$.token");
        long ana = id(pide(post("/api/empleados"), admin, "{'nombre':'Ana','rol':'CAMARERO','pin':'1234'}"), "$.id");
        camarero = lee(pide(post("/api/auth/empleado"), dispositivo, "{'empleadoId':" + ana + ",'pin':'1234'}"), "$.token");
    }

    @AfterEach
    void limpiar() {
        enRestaurante(() -> {
            inventario.deleteAll();
            proveedores.deleteAll();
            empleados.deleteAll();
            dispositivos.deleteAll();
            return null;
        });
        restaurantes.delete(r);
    }

    private long ingrediente(String nombre, String cantidad, Long proveedor) throws Exception {
        return id(pide(post("/api/inventario"), admin, "{'nombreIngrediente':'" + nombre + "','cantidad':" + cantidad + ",'unidad':'kg','proveedorId':" + proveedor + "}")
                .andExpect(status().isCreated()), "$.id");
    }

    @Test
    void proveedores_altaCambioYBorrado_sinPerderLosIngredientes() throws Exception {
        String cuerpo = "{'nombre':'Pescados Rías','contacto':'Marta','telefono':'600 000 000','correo':'pedidos@rias.example'}";
        pide(post("/api/proveedores"), camarero, cuerpo).andExpect(status().isForbidden());
        pide(post("/api/proveedores"), admin, "{'nombre':' '}").andExpect(status().isBadRequest());
        pide(post("/api/proveedores"), admin, "{'nombre':'X','correo':'no-es-un-correo'}").andExpect(status().isBadRequest());
        long rias = id(pide(post("/api/proveedores"), admin, cuerpo).andExpect(status().isCreated()), "$.id");
        pide(put("/api/proveedores/" + rias), admin, cuerpo.replace("Marta", "Uxío")).andExpect(jsonPath("$.contacto").value("Uxío"));

        long pulpo = ingrediente("Pulpo", "2", rias); // sin mínimo: queda en 0
        pide(get("/api/inventario/" + pulpo), admin, null).andExpect(jsonPath("$.proveedorId").value(rias)).andExpect(jsonPath("$.stockMinimo").value(0));
        pide(post("/api/inventario"), admin, "{'nombreIngrediente':'Sal','cantidad':1,'unidad':'kg','proveedorId':999999999}").andExpect(status().isNotFound());

        pide(delete("/api/proveedores/" + rias), admin, null).andExpect(status().isNoContent());
        pide(get("/api/inventario/" + pulpo), admin, null).andExpect(status().isOk()).andExpect(jsonPath("$.proveedorId").isEmpty());
        pide(delete("/api/proveedores/" + rias), admin, null).andExpect(status().isNotFound());
    }

    @Test
    void entradaDeVarios_oTodosONinguno() throws Exception {
        long pulpo = ingrediente("Pulpo", "2", null), patata = ingrediente("Patata", "10", null);
        pide(post("/api/inventario/entradas"), admin, "{'lineas':[{'id':" + pulpo + ",'cantidad':1.5},{'id':" + patata + ",'cantidad':20}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].cantidad").value(3.5)).andExpect(jsonPath("$[1].cantidad").value(30));

        pide(post("/api/inventario/entradas"), admin, "{'lineas':[{'id':" + pulpo + ",'cantidad':1},{'id':999999999,'cantidad':1}]}").andExpect(status().isNotFound());
        pide(post("/api/inventario/entradas"), admin, "{'lineas':[{'id':" + pulpo + ",'cantidad':0}]}").andExpect(status().isBadRequest());
        pide(post("/api/inventario/entradas"), admin, "{'lineas':[]}").andExpect(status().isBadRequest());
        assertThat(enRestaurante(() -> inventario.findById(pulpo).orElseThrow().getCantidad())).isEqualByComparingTo("3.5");
    }

    @Test
    void sinElModulo_noHayProveedores() throws Exception {
        r.setInventarioHabilitado(false);
        r = restaurantes.save(r);
        pide(get("/api/proveedores"), admin, null).andExpect(status().isForbidden());
        pide(post("/api/inventario/entradas"), admin, "{'lineas':[{'id':1,'cantidad':1}]}").andExpect(status().isForbidden());
    }
}
