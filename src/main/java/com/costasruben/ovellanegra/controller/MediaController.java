package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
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

        String nombreArchivo = sanearNombreArchivo(file.getOriginalFilename());
        String restaurante = String.valueOf(TenantContext.requerido());

        try {
            // Una carpeta por restaurante: dos clientes con "tortilla.jpg" no se pisan.
            Path carpeta = Paths.get(uploadDir, restaurante, tipo).toAbsolutePath();
            Files.createDirectories(carpeta);
            // Copy explícito con REPLACE_EXISTING: si ya hay un archivo con ese
            // nombre (misma foto subida de nuevo, o nombre repetido entre
            // platos), se sobrescribe en vez de fallar.
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, carpeta.resolve(nombreArchivo), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new RestauranteException("No se pudo guardar la imagen: " + e.getMessage());
        }

        return Map.of("url", "/uploads/" + restaurante + "/" + tipo + "/" + nombreArchivo);
    }

    /**
     * Conserva el nombre real del archivo (para que sea reconocible en la
     * carpeta) pero se queda solo con el nombre final —sin ruta— y sustituye
     * cualquier carácter que no sea alfanumérico/punto/guion, evitando así
     * path traversal (ej. "../../evil.jpg") o nombres con caracteres raros.
     * Si tras sanear no queda un nombre usable, cae a un UUID.
     */
    private String sanearNombreArchivo(String nombreOriginal) {
        String nombre = nombreOriginal == null ? "" : Paths.get(nombreOriginal).getFileName().toString();
        nombre = nombre.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (nombre.isBlank() || nombre.equals(".") || nombre.equals("..")) {
            nombre = UUID.randomUUID() + extraerExtension(nombreOriginal);
        }
        return nombre;
    }

    private String extraerExtension(String nombreOriginal) {
        if (nombreOriginal == null) return "";
        int idx = nombreOriginal.lastIndexOf('.');
        return idx >= 0 ? nombreOriginal.substring(idx) : "";
    }
}
