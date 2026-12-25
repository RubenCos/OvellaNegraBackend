package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.IdempotenciaStore;
import com.costasruben.ovellanegra.tenant.IdempotencyFilter;
import com.costasruben.ovellanegra.tenant.TenantFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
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
    private final IdempotenciaStore idempotenciaStore;
    private final EstadoAccesoCache estadoAccesoCache;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                // CORS con CorsConfig, delante de todo: también en los 401/403 de Security.
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // El preflight de CORS no lleva token (el filtro CORS ya lo responde antes).
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // La página de error interna: si exigiera rol, un 403 acabaría
                        // como 401 al reenviarse aquí (en ese reenvío ya no hay JWT).
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/auth/login", "/api/auth/dispositivo", "/api/auth/soporte").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        // Fotos de platos/ingredientes servidas como recurso estático
                        // (WebConfig.java): las etiquetas <img> no pueden mandar el
                        // header Authorization, así que tienen que quedar públicas.
                        .requestMatchers("/uploads/**").permitAll()
                        // Cliente en mesa (QR): sin login, el restaurante sale del slug.
                        .requestMatchers("/api/public/**").permitAll()
                        // Operador del SaaS: su login es público; el resto, solo con token PLATAFORMA.
                        .requestMatchers("/api/plataforma/login").permitAll()
                        .requestMatchers("/api/plataforma/**").hasRole("PLATAFORMA")
                        // El dueño de varios locales, antes de entrar en uno: elegir y ver sus cifras. Nada más.
                        .requestMatchers("/api/propietario/**").hasRole("PROPIETARIO")
                        // Un dispositivo sin nadie dentro solo puede mostrar quién entra y validar el PIN.
                        .requestMatchers("/api/auth/empleado", "/api/dispositivo/**").hasRole("DISPOSITIVO")
                        .requestMatchers("/api/empleados/**", "/api/dispositivos/**", "/api/informes/**", "/api/proveedores/**").hasRole("ADMIN")
                        // Qué TPV hace de puente se decide en el propio TPV: la petición tiene que venir de un dispositivo.
                        .requestMatchers("/api/red/**").hasRole("ENCARGADO")
                        .requestMatchers("/api/mesas/qr", "/api/mesas/*/qr").hasRole("ADMIN")
                        // Las mesas las pone el dueño en el plano, y su estado lo llevan las comandas y el cobro: en la sala nadie lo toca a mano.
                        .requestMatchers(HttpMethod.POST, "/api/mesas").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/mesas/*/estado", "/api/mesas/*/posicion").hasRole("ADMIN")
                        // El nombre y el logo se ven antes de meter el PIN.
                        .requestMatchers(HttpMethod.GET, "/api/config/marca").hasAnyRole("ADMIN", "EMPLEADO", "DISPOSITIVO")
                        .requestMatchers(HttpMethod.GET, "/api/zonas/**").hasAnyRole("ADMIN", "EMPLEADO")
                        .requestMatchers("/api/zonas/**").hasRole("ADMIN")
                        // La carta la lee cualquiera que trabaje; la cambia quien prepara el día. Borrar, solo el dueño.
                        .requestMatchers(HttpMethod.GET, "/api/opciones", "/api/menus", "/api/carta/**").hasAnyRole("ADMIN", "EMPLEADO")
                        .requestMatchers(HttpMethod.DELETE, "/api/carta/**").hasRole("ADMIN")
                        .requestMatchers("/api/carta/**", "/api/menus/**").hasAnyRole("ADMIN", "ENCARGADO")
                        .requestMatchers("/api/opciones/**", "/api/inventario/**", "/api/plato-ingredientes/**", "/api/media/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/caja/cierre", "/api/caja/movimientos").hasAnyRole("ADMIN", "ENCARGADO")
                        .requestMatchers(HttpMethod.PATCH, "/api/config/caja", "/api/config/marca", "/api/config/pedidos", "/api/config/pin").hasRole("ADMIN")
                        .requestMatchers("/api/config/accesos", "/api/config/modelo").hasRole("ADMIN")
                        // El canje por una completa lo hace quien cobra: el cliente la pide con la cuenta en la mano.
                        .requestMatchers(HttpMethod.POST, "/api/cobro/tickets/*/completa").hasAnyRole("ADMIN", "EMPLEADO")
                        // Descuentos, facturas emitidas, devoluciones y anulaciones: solo quien responde de la caja.
                        .requestMatchers("/api/cobro/mesas/**").hasAnyRole("ADMIN", "ENCARGADO")
                        .requestMatchers(HttpMethod.GET, "/api/caja/responsables").hasAnyRole("ADMIN", "ENCARGADO")
                        .requestMatchers("/api/cobro/tickets", "/api/cobro/tickets/**").hasAnyRole("ADMIN", "ENCARGADO")
                        .anyRequest().hasAnyRole("ADMIN", "EMPLEADO"))
                .exceptionHandling(e -> e.authenticationEntryPoint(authenticationEntryPoint))
                .addFilterBefore(new JwtAuthFilter(jwtService, estadoAccesoCache), UsernamePasswordAuthenticationFilter.class)
                // Después del JWT: necesita la autenticación ya resuelta para sacar el restaurante.
                .addFilterAfter(new TenantFilter(restauranteRepository), JwtAuthFilter.class)
                // Después del tenant: las claves de idempotencia son por restaurante.
                .addFilterAfter(new IdempotencyFilter(idempotenciaStore), TenantFilter.class);
        return http.build();
    }
}
