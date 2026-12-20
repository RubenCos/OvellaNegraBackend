package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantFilter;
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
    private final RestauranteRepository restauranteRepository;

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
                        // Cliente en mesa (QR): sin login, el restaurante sale del slug.
                        .requestMatchers("/api/public/**").permitAll()
                        // Alta de restaurantes: la protege la cabecera X-Platform-Key en el controller.
                        .requestMatchers("/api/plataforma/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(authenticationEntryPoint))
                .addFilterBefore(new JwtAuthFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                // Después del JWT: necesita la autenticación ya resuelta para sacar el restaurante.
                .addFilterAfter(new TenantFilter(restauranteRepository), JwtAuthFilter.class);
        return http.build();
    }
}
