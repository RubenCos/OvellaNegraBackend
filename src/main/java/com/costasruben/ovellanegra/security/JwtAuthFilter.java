package com.costasruben.ovellanegra.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Autentica con el JWT del header Authorization. El principal es la {@link Sesion}
 * del token y sus permisos salen del tipo: ROLE_ADMIN, ROLE_DISPOSITIVO o
 * ROLE_EMPLEADO + ROLE_{rol}.
 *
 * No es un @Component: si lo fuera, @WebMvcTest lo instanciaría igualmente
 * (escanea beans de tipo Filter) sin resolver su dependencia JwtService, y
 * rompería todos los tests de controlador existentes. Se construye a mano
 * dentro de SecurityConfig, que esos slices ya excluyen.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Sesion sesion = jwtService.leerSesion(jwtService.validar(header.substring(7)));
                List<SimpleGrantedAuthority> permisos = new ArrayList<>();
                permisos.add(new SimpleGrantedAuthority("ROLE_" + sesion.tipo().name()));
                if (sesion.rol() != null) permisos.add(new SimpleGrantedAuthority("ROLE_" + sesion.rol().name()));
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(sesion, null, permisos);
                // El id del restaurante viaja en los details: TenantFilter lo usa para fijar el tenant.
                auth.setDetails(sesion.restauranteId());
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (Exception ignored) {
                // Token inválido/caducado: se deja sin autenticar; el entry point
                // de seguridad responde 401 más abajo en la cadena.
            }
        }
        chain.doFilter(request, response);
    }
}
