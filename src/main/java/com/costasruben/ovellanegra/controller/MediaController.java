package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.exception.RestauranteException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/media")
@RequiredArgsConstructor
public class MediaController {

    private static final Set<String> TIPOS_PERMITIDOS = Set.of("platos", "ingredientes");

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    /** POST /api/media/{tipo} (multipart, campo "file") — tipo: platos | ingredientes */
    @PostMapping("/{tipo}")
    public Map<String, String> subir(@PathVariable String tipo, @RequestParam("file") MultipartFile file) {
        if (!TIPOS_PERMITIDOS.contains(tipo)) {
            throw new RestauranteException("Tipo de imagen no válido: " + tipo);
        }
        if (file.isEmpty()) {
            throw new RestauranteException("El archivo está vacío");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new RestauranteException("El archivo debe ser una imagen");
        }

        String extension = extraerExtension(file.getOriginalFilename());
        String nombreArchivo = UUID.randomUUID() + extension;

        try {
            Path carpeta = Paths.get(uploadDir, tipo).toAbsolutePath();
            Files.createDirectories(carpeta);
            file.transferTo(carpeta.resolve(nombreArchivo));
        } catch (IOException e) {
            throw new RestauranteException("No se pudo guardar la imagen: " + e.getMessage());
        }

        return Map.of("url", "/uploads/" + tipo + "/" + nombreArchivo);
    }

    private String extraerExtension(String nombreOriginal) {
        if (nombreOriginal == null) return "";
        int idx = nombreOriginal.lastIndexOf('.');
        return idx >= 0 ? nombreOriginal.substring(idx) : "";
    }
}
