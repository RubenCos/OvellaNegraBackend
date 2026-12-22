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

    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1};
    private static final byte[] WEBP = "RIFF0000WEBPxx".getBytes();

    private String subir(String tipo, String nombre, String contentType, byte[] contenido) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(mockMvc.perform(multipart("/api/media/" + tipo)
                        .file(new MockMultipartFile("file", nombre, contentType, contenido)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.url");
    }

    @Test
    void subir_guardaElContenido_conSuNombreYLaExtensionDeLoQueEs() throws Exception {
        String url = subir("platos", "codillo.jpeg", "image/jpeg", JPG);
        assertThat(url).matches("/uploads/7/platos/codillo-[0-9a-f]{8}\\.jpg");
        assertThat(Files.readAllBytes(uploadDir.resolve(url.substring("/uploads/".length())))).isEqualTo(JPG);

        assertThat(subir("logos", "Foto Plato (1)!.jpg", "image/jpeg", PNG)).matches("/uploads/7/logos/Foto_Plato__1__-[0-9a-f]{8}\\.png");
        assertThat(subir("planos", "", "application/octet-stream", WEBP)).matches("/uploads/7/planos/imagen-[0-9a-f]{8}\\.webp");
    }

    @Test
    void subir_conRutaEnElNombre_guardaSoloDentroDeLaCarpeta() throws Exception {
        assertThat(subir("platos", "../../evil.jpg", "image/jpeg", JPG)).matches("/uploads/7/platos/evil-[0-9a-f]{8}\\.jpg");
        assertThat(subir("platos", "..\\..\\evil.jpg", "image/jpeg", JPG)).matches("/uploads/7/platos/evil-[0-9a-f]{8}\\.jpg");
    }

    @Test
    void subir_dosConElMismoNombre_noSePisan() throws Exception {
        assertThat(subir("platos", "foto.jpg", "image/jpeg", JPG)).isNotEqualTo(subir("platos", "foto.jpg", "image/jpeg", JPG));
    }

    @Test
    void subir_loQueNoEsUnaFoto_devuelve400_aunqueDigaSerlo() throws Exception {
        for (String contenido : java.util.List.of("<svg onload=alert(1)>", "<html>", "x"))
            mockMvc.perform(multipart("/api/media/logos").file(new MockMultipartFile("file", "logo.png", "image/png", contenido.getBytes())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("La imagen tiene que ser JPG, PNG o WebP."));
        mockMvc.perform(multipart("/api/media/logos").file(new MockMultipartFile("file", "logo.svg", "image/svg+xml", "<svg/>".getBytes())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void subir_conTipoInvalido_devuelve400() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", JPG);

        mockMvc.perform(multipart("/api/media/otros").file(file))
                .andExpect(status().isBadRequest());
    }

    @Test
    void subir_conArchivoVacio_devuelve400() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", new byte[0]);

        mockMvc.perform(multipart("/api/media/platos").file(file))
                .andExpect(status().isBadRequest());
    }
}
