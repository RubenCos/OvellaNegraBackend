package com.costasruben.ovellanegra.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class CorsConfig {

    /**
     * Lista de orígenes permitidos, definida en application.properties.
     * Ejemplo: cors.allowed-origins=http://localhost:63343,http://localhost:5173
     */
    @Value("${cors.allowed-origins}")
    private String[] allowedOrigins;

    /**
     * Lo aplica Spring Security (SecurityConfig) antes que su propia autenticación: así también los
     * 401 y 403 llevan las cabeceras CORS. Sin ellas el navegador no deja leerlos y, para un cliente de
     * otro origen (la app Tauri), un token caducado parecería un fallo de red.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(allowedOrigins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // El TPV lee si una respuesta es repetida por idempotencia y cuándo reintentar.
        config.setExposedHeaders(List.of("Idempotent-Replay", "Retry-After"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L); // cachea el preflight 1 hora
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        // El TPV guarda el logo para imprimirlo sin conexión: lo lee con fetch, no solo con <img>.
        source.registerCorsConfiguration("/uploads/**", config);
        return source;
    }
}
