package com.costasruben.ovellanegra.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtService jwtService;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // El preflight de CORS no lleva token; sin esto, Security lo
                        // bloquearía con 401 antes de que CorsConfig llegue a responder.
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/auth/login").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        // Fotos de platos/ingredientes servidas como recurso estático
                        // (WebConfig.java): las etiquetas <img> no pueden mandar el
                        // header Authorization, así que tienen que quedar públicas.
                        .requestMatchers("/uploads/**").permitAll()
                        // Gestión de carta (incluye platos no disponibles): solo backoffice.
                        // Debe ir antes que el permitAll de abajo, que si no la cubriría también.
                        .requestMatchers(HttpMethod.GET, "/api/carta/admin/**").authenticated()
                        // Carta de platos: lectura pública para el cliente;
                        // crear/editar/eliminar sigue requiriendo autenticación.
                        .requestMatchers(HttpMethod.GET, "/api/carta/**").permitAll()
                        // Mesas: el cliente necesita listarlas para elegir la suya al
                        // entrar (sin login); crear/cambiar estado sigue protegido.
                        .requestMatchers(HttpMethod.GET, "/api/mesas/**").permitAll()
                        // Comandas: el cliente crea su pedido y consulta su propio
                        // estado sin login; el resto (activas, cambios de estado) es
                        // solo para cocina/barra autenticadas.
                        .requestMatchers(HttpMethod.POST, "/api/comandas").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/comandas/mesa/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(authenticationEntryPoint))
                .addFilterBefore(new JwtAuthFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
