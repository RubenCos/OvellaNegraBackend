package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.repository.RestauranteRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fija el restaurante de la petición: por slug en las rutas públicas
 * (/api/public/{slug}/...) o por el id del JWT en el resto.
 * Se construye en SecurityConfig (no es @Component) por el mismo motivo que JwtAuthFilter.
 */
public class TenantFilter extends OncePerRequestFilter {

    private static final Pattern RUTA_PUBLICA = Pattern.compile("^/api/public/([^/]+)(/.*)?$");

    private final RestauranteRepository restauranteRepository;

    public TenantFilter(RestauranteRepository restauranteRepository) {
        this.restauranteRepository = restauranteRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            Matcher m = RUTA_PUBLICA.matcher(request.getRequestURI().substring(request.getContextPath().length()));
            if (m.matches()) {
                Optional<Long> id = restauranteRepository.findBySlugAndActivoTrue(m.group(1)).map(r -> r.getId());
                if (id.isEmpty()) {
                    response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"Restaurante no encontrado\"}");
                    return;
                }
                TenantContext.set(id.get());
            } else {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getDetails() instanceof Long rid) {
                    TenantContext.set(rid);
                }
            }
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
