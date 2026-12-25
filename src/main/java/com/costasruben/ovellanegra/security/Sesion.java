package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/**
 * Lo que dice el JWT de la petición en curso. Es el principal de la autenticación;
 * los campos de dispositivo y empleado son null cuando el token no los lleva.
 */
public record Sesion(String subject, Long restauranteId, TipoToken tipo,
                     Long dispositivoId, String serie,
                     Long empleadoId, String empleadoNombre, RolEmpleado rol, Long propietarioId) {

    public Sesion(String subject, Long restauranteId, TipoToken tipo, Long dispositivoId, String serie,
                  Long empleadoId, String empleadoNombre, RolEmpleado rol) {
        this(subject, restauranteId, tipo, dispositivoId, serie, empleadoId, empleadoNombre, rol, null);
    }

    /** Sesión de la petición actual, si la hay. */
    public static Optional<Sesion> actual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Sesion s ? Optional.of(s) : Optional.empty();
    }

    @Override
    public String toString() { return subject; }
}
