package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.enums.TipoToken;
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
 * del token y sus permisos salen del tipo: ROLE_ADMIN, ROLE_DISPOSITIVO,
 * ROLE_EMPLEADO + ROLE_{rol}, ROLE_PLATAFORMA o ROLE_PROPIETARIO.
 * <p>
 * Un token válido no basta: si su restaurante está suspendido responde 403
 * (RESTAURANTE_SUSPENDIDO); si su dispositivo se revocó, 401 (DISPOSITIVO_REVOCADO); y si es de un dueño
 * que ya no lo es, 401 (ACCESO_RETIRADO).
 * <p>
 * No es un @Component: si lo fuera, @WebMvcTest lo instanciaría igualmente
 * (escanea beans de tipo Filter) sin resolver sus dependencias, y rompería
 * todos los tests de controlador. Se construye a mano dentro de SecurityConfig.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final EstadoAccesoCache estadoAcceso;

    public JwtAuthFilter(JwtService jwtService, EstadoAccesoCache estadoAcceso) {
        this.jwtService = jwtService;
        this.estadoAcceso = estadoAcceso;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            Sesion sesion = null;
            try {
                sesion = jwtService.leerSesion(jwtService.validar(header.substring(7)));
            } catch (Exception ignored) {
                // Token inválido/caducado: se deja sin autenticar; el entry point
                // de seguridad responde 401 más abajo en la cadena.
            }
            if (sesion != null) {
                if (sesion.restauranteId() != null && !estadoAcceso.restauranteActivo(sesion.restauranteId())) {
                    rechazar(response, HttpServletResponse.SC_FORBIDDEN, "Restaurante suspendido", "RESTAURANTE_SUSPENDIDO");
                    return;
                }
                if (sesion.tipo() != TipoToken.ADMIN && sesion.dispositivoId() != null
                        && !estadoAcceso.dispositivoActivo(sesion.restauranteId(), sesion.dispositivoId())) {
                    rechazar(response, HttpServletResponse.SC_UNAUTHORIZED, "Dispositivo revocado", "DISPOSITIVO_REVOCADO");
                    return;
                }
                if (sesion.propietarioId() != null && !estadoAcceso.propietarioVigente(sesion.propietarioId(), sesion.restauranteId())) {
                    rechazar(response, HttpServletResponse.SC_UNAUTHORIZED, "Ya no tienes acceso a este establecimiento", "ACCESO_RETIRADO");
                    return;
                }
                autenticar(sesion);
            }
        }
        chain.doFilter(request, response);
    }

    private static void autenticar(Sesion sesion) {
        List<SimpleGrantedAuthority> permisos = new ArrayList<>();
        permisos.add(new SimpleGrantedAuthority("ROLE_" + sesion.tipo().name()));
        if (sesion.rol() != null) permisos.add(new SimpleGrantedAuthority("ROLE_" + sesion.rol().name()));
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(sesion, null, permisos);
        // El id del restaurante viaja en los details: TenantFilter lo usa para fijar el tenant.
        auth.setDetails(sesion.restauranteId());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private static void rechazar(HttpServletResponse response, int status, String error, String codigo) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"" + error + "\",\"codigo\":\"" + codigo + "\"}");
    }
}
