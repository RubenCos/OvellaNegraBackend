package com.costasruben.ovellanegra.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Con app.modulo-inventario.enabled=false, InventarioController no se registra como
 * bean (@ConditionalOnProperty): la petición no la resuelve ningún @RequestMapping y
 * cae al resolvedor de recursos estáticos de Spring (NoResourceFoundException), la
 * misma señal que si la ruta nunca hubiera existido.
 */
@WebMvcTest(InventarioController.class)
@AutoConfigureMockMvc(addFilters = false)
@TestPropertySource(properties = "app.modulo-inventario.enabled=false")
class InventarioControllerDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void moduloDesactivado_noHayControladorQueResuelvaLaRuta() throws Exception {
        var result = mockMvc.perform(get("/api/inventario")).andReturn();

        assertThat(result.getResolvedException()).isInstanceOf(NoResourceFoundException.class);
    }
}
