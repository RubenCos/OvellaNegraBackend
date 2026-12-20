package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MediaController.class)
@AutoConfigureMockMvc(addFilters = false)
class MediaControllerTest {

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void registrarUploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", uploadDir::toString);
    }

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void fijarRestaurante() {
        TenantContext.set(7L);
    }

    @AfterEach
    void limpiarRestaurante() {
        TenantContext.clear();
    }

    @Test
    void subir_conArchivoValido_conservaElNombreOriginal() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "codillo.jpg", "image/jpeg", "contenido".getBytes());

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("/uploads/7/platos/codillo.jpg"));

        assertThat(Files.readString(uploadDir.resolve("7/platos/codillo.jpg"))).isEqualTo("contenido");
    }

    @Test
    void subir_conNombreConCaracteresRaros_losSaneaSinRomperExtension() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "Foto Plato (1)!.png", "image/png", "img".getBytes());

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("/uploads/7/platos/Foto_Plato__1__.png"));
    }

    @Test
    void subir_conIntentoDePathTraversal_guardaSoloDentroDeLaCarpeta() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "../../evil.jpg", "image/jpeg", "x".getBytes());

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("/uploads/7/platos/evil.jpg"));

        assertThat(Files.exists(uploadDir.resolve("7/platos/evil.jpg"))).isTrue();
    }

    @Test
    void subir_conNombreYaExistente_sobrescribeElArchivo() throws Exception {
        MockMultipartFile primero = new MockMultipartFile("file", "codillo.jpg", "image/jpeg", "version1".getBytes());
        MockMultipartFile segundo = new MockMultipartFile("file", "codillo.jpg", "image/jpeg", "version2".getBytes());

        mockMvc.perform(multipart("/api/media/platos").file(primero)).andExpect(status().isOk());
        mockMvc.perform(multipart("/api/media/platos").file(segundo)).andExpect(status().isOk());

        assertThat(Files.readString(uploadDir.resolve("7/platos/codillo.jpg"))).isEqualTo("version2");
    }

    @Test
    void subir_conTipoInvalido_devuelve400() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", "x".getBytes());

        mockMvc.perform(multipart("/api/media/otros").file(file))
                .andExpect(status().isBadRequest());
    }

    @Test
    void subir_conArchivoVacio_devuelve400() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", new byte[0]);

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isBadRequest());
    }

    @Test
    void subir_conContentTypeNoImagen_devuelve400() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "documento.pdf", "application/pdf", "x".getBytes());

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isBadRequest());
    }
}
