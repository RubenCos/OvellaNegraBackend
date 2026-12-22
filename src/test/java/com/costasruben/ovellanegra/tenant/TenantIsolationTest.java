package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Aislamiento real entre restaurantes contra la BD (MySQL local), con toda la
 * cadena de filtros: dos restaurantes con una mesa número 1 cada uno.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TenantIsolationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private RestauranteRepository restauranteRepository;
    @Autowired private MesaRepository mesaRepository;
    @Autowired private JwtService jwtService;
    @Autowired private TransactionTemplate tx;

    private Restaurante a, b;
    private Long mesaA, mesaB;

    /** Cada bloque en su propia transacción: Hibernate fija el tenant al abrir la sesión. */
    private <T> T comoRestaurante(Restaurante r, Supplier<T> accion) {
        TenantContext.set(r.getId());
        try {
            return tx.execute(st -> accion.get());
        } finally {
            TenantContext.clear();
        }
    }

    private Long crearMesa(Restaurante r) {
        return comoRestaurante(r, () -> mesaRepository.save(Mesa.builder().numero(1).capacidad(4).build()).getId());
    }

    @BeforeEach
    void preparar() {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        a = restauranteRepository.save(new Restaurante("A", "test-a-" + sufijo, "TA" + sufijo, "x", false));
        b = restauranteRepository.save(new Restaurante("B", "test-b-" + sufijo, "TB" + sufijo, "x", false));
        mesaA = crearMesa(a);
        mesaB = crearMesa(b); // mismo número de mesa en otro restaurante: la unicidad es por restaurante
    }

    @AfterEach
    void limpiar() {
        comoRestaurante(a, () -> { mesaRepository.deleteAll(); return null; });
        comoRestaurante(b, () -> { mesaRepository.deleteAll(); return null; });
        restauranteRepository.deleteAll(java.util.List.of(a, b));
    }

    @Test
    void repositorio_soloVeLasFilasDelRestauranteActual() {
        assertThat(comoRestaurante(a, () -> mesaRepository.findAll())).extracting(Mesa::getId).containsExactly(mesaA);
        assertThat(comoRestaurante(a, () -> mesaRepository.findById(mesaB))).isEmpty();
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    void rutaPublica_devuelveLaMesaDeSuRestaurante() throws Exception {
        String deA = comoRestaurante(a, () -> mesaRepository.findById(mesaA).orElseThrow().getCodigoQr());
        mockMvc.perform(get("/api/public/" + a.getSlug() + "/mesa/" + deA)).andExpect(status().isOk()).andExpect(jsonPath("$.numero").value(1));
        mockMvc.perform(get("/api/public/" + b.getSlug() + "/mesa/" + deA)).andExpect(status().isNotFound());
    }

    @Test
    void rutaPublica_noPuedePedirEnUnaMesaDeOtroRestaurante() throws Exception {
        String deB = comoRestaurante(b, () -> mesaRepository.findById(mesaB).orElseThrow().getCodigoQr());
        mockMvc.perform(post("/api/public/" + a.getSlug() + "/mesa/" + deB + "/pedidos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineas\":[{\"platoId\":1,\"cantidad\":1}]}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rutaPrivada_conTokenDeA_noVeLaMesaDeB() throws Exception {
        String token = jwtService.generarToken(a.getCodigo(), a.getId());
        mockMvc.perform(get("/api/mesas/" + mesaA).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/mesas/" + mesaB).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
    }

    @Test
    void rutaPrivada_sinToken_devuelve401() throws Exception {
        mockMvc.perform(get("/api/mesas")).andExpect(status().isUnauthorized());
    }

    @Test
    void rutaPublica_conSlugInexistente_devuelve404() throws Exception {
        mockMvc.perform(get("/api/public/no-existe-" + UUID.randomUUID() + "/carta")).andExpect(status().isNotFound());
    }
}
