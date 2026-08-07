package com.costasruben.ovellanegra.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConfigController.class)
@AutoConfigureMockMvc(addFilters = false)
@TestPropertySource(properties = "app.modulo-inventario.enabled=false")
class ConfigControllerDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void modules_conPropiedadFalse_inventarioDeshabilitado() throws Exception {
        mockMvc.perform(get("/api/config/modules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventario").value(false));
    }
}
