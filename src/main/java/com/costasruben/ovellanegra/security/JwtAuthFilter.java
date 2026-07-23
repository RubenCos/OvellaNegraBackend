package com.costasruben.ovellanegra.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * No hay usuarios individuales: el "sujeto" del token es el código del
 * restaurante. Un token válido basta para autenticar cualquier petición.
 *
 * No es un @Component: si lo fuera, @WebMvcTest lo instanciaría igualmente
 * (escanea beans de tipo Filter) sin resolver su dependencia JwtService, y
 * rompería todos los tests de controlador existentes. Se construye a mano
 * dentro de SecurityConfig, que esos slices ya excluyen.
 */
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                String subject = jwtService.validarYObtenerSubject(header.substring(7));
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(subject, null, List.of()));
            } catch (Exception ignored) {
                // Token inválido/caducado: se deja sin autenticar; el entry point
                // de seguridad responde 401 más abajo en la cadena.
            }
        }
        chain.doFilter(request, response);
    }
}
