package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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

    private static final Set<String> TIPOS_PERMITIDOS = Set.of("platos", "ingredientes", "logos", "planos", "portadas");

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    /** POST /api/media/{tipo} (multipart, campo "file") — tipo: platos | ingredientes | logos | planos | portadas */
    @PostMapping("/{tipo}")
    public Map<String, String> subir(@PathVariable String tipo, @RequestParam("file") MultipartFile file) {
        if (!TIPOS_PERMITIDOS.contains(tipo)) {
            throw new RestauranteException("Tipo de imagen no válido: " + tipo);
        }
        if (file.isEmpty()) {
            throw new RestauranteException("El archivo está vacío");
        }
        String restaurante = String.valueOf(TenantContext.requerido());
        try {
            String nombreArchivo = nombreUnico(file.getOriginalFilename(), extension(file));
            // Una carpeta por restaurante.
            Path carpeta = Paths.get(uploadDir, restaurante, tipo).toAbsolutePath();
            Files.createDirectories(carpeta);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, carpeta.resolve(nombreArchivo));
            }
            return Map.of("url", "/uploads/" + restaurante + "/" + tipo + "/" + nombreArchivo);
        } catch (IOException e) {
            throw new RestauranteException("No se pudo guardar la imagen: " + e.getMessage());
        }
    }

    /**
     * La extensión sale del contenido, no de lo que diga quien la sube: estos ficheros se sirven en
     * abierto, y un SVG o un HTML disfrazado de foto podría llevar código.
     */
    private static String extension(MultipartFile file) throws IOException {
        byte[] b = new byte[12];
        int n;
        try (InputStream in = file.getInputStream()) {
            n = in.readNBytes(b, 0, b.length);
        }
        String cabecera = new String(b, 0, n, StandardCharsets.ISO_8859_1);
        if (cabecera.startsWith("\u00FF\u00D8\u00FF")) return ".jpg";
        if (cabecera.startsWith("\u0089PNG")) return ".png";
        if (cabecera.startsWith("RIFF") && cabecera.startsWith("WEBP", 8)) return ".webp";
        throw new RestauranteException("La imagen tiene que ser JPG, PNG o WebP.");
    }

    /**
     * El nombre original, para reconocerla en la carpeta, sin ruta ni caracteres raros (evita salir de ella)
     * y con un final al azar: dos platos con «foto.jpg» no se pisan, y un logo nuevo no sale de la caché.
     */
    private static String nombreUnico(String original, String extension) {
        String nombre = original == null ? "" : original.replaceAll(".*[/\\\\]", "").replaceAll("\\.[^.]*$", "")
                .replaceAll("[^a-zA-Z0-9_-]", "_");
        if (nombre.length() > 60) nombre = nombre.substring(0, 60);
        return (nombre.isBlank() ? "imagen" : nombre) + "-" + UUID.randomUUID().toString().substring(0, 8) + extension;
    }
}
