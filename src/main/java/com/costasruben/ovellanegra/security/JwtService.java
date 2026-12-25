package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.enums.TipoDispositivo;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;

@Service
public class JwtService {

    private static final String CLAIM_RESTAURANTE = "rid";
    private static final String CLAIM_TIPO = "typ";
    private static final String CLAIM_DISPOSITIVO = "did";
    private static final String CLAIM_SERIE = "serie";
    private static final String CLAIM_EMPLEADO = "eid";
    private static final String CLAIM_PROPIETARIO = "pid";
    private static final String CLAIM_NOMBRE = "nombre";
    private static final String CLAIM_ROL = "rol";
    /** Qué pantalla es el dispositivo (TPV, COCINA o BARRA): el frontend abre la sala o la cocina. */
    private static final String CLAIM_ESTACION = "estacion";
    /** Un dispositivo se registra una vez y no debería volver a pedir credenciales del restaurante. */
    private static final Duration VIDA_DISPOSITIVO = Duration.ofDays(365);
    /** Un turno largo; al día siguiente el empleado vuelve a meter su PIN. */
    private static final Duration VIDA_EMPLEADO = Duration.ofHours(12);
    /** Una jornada de trabajo en el panel de plataforma. */
    private static final Duration VIDA_PLATAFORMA = Duration.ofHours(8);
    private static final Duration VIDA_SOPORTE = Duration.ofHours(1);

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret}") String secret, @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret));
        this.expirationMs = expirationMs;
    }

    /** Token del restaurante (backoffice). El subject es su código; "rid" fija el tenant de cada petición. */
    public String generarToken(String subject, Long restauranteId) {
        return base(subject, restauranteId, TipoToken.ADMIN, Duration.ofMillis(expirationMs)).compact();
    }

    public String generarTokenDispositivo(Long restauranteId, Long dispositivoId, String serie, TipoDispositivo estacion) {
        return base(serie, restauranteId, TipoToken.DISPOSITIVO, VIDA_DISPOSITIVO)
                .claim(CLAIM_DISPOSITIVO, dispositivoId)
                .claim(CLAIM_SERIE, serie)
                .claim(CLAIM_ESTACION, estacion.name())
                .compact();
    }

    public String generarTokenEmpleado(Sesion dispositivo, TipoDispositivo estacion, Long empleadoId, String nombre, RolEmpleado rol) {
        return base(nombre, dispositivo.restauranteId(), TipoToken.EMPLEADO, VIDA_EMPLEADO)
                .claim(CLAIM_DISPOSITIVO, dispositivo.dispositivoId())
                .claim(CLAIM_SERIE, dispositivo.serie())
                .claim(CLAIM_ESTACION, estacion.name())
                .claim(CLAIM_EMPLEADO, empleadoId)
                .claim(CLAIM_NOMBRE, nombre)
                .claim(CLAIM_ROL, rol.name())
                .compact();
    }

    /** Token del operador del SaaS: sin restaurante, solo sirve para /api/plataforma/**. */
    public String generarTokenPlataforma(String usuario) {
        return base(usuario, null, TipoToken.PLATAFORMA, VIDA_PLATAFORMA).compact();
    }

    /** El operador ayudando en un backoffice: lo mismo que el dueño, durante una hora. */
    public String generarTokenSoporte(String codigo, Long restauranteId) {
        return base(codigo, restauranteId, TipoToken.ADMIN, VIDA_SOPORTE).compact();
    }

    /** El dueño de varios locales, antes de elegir uno: solo sirve para /api/propietario/**. */
    public String generarTokenPropietario(String codigo, Long propietarioId) {
        return base(codigo, null, TipoToken.PROPIETARIO, Duration.ofMillis(expirationMs)).claim(CLAIM_PROPIETARIO, propietarioId).compact();
    }

    /** El dueño dentro de uno de sus locales. Lleva quién es: si deja de ser suyo, el token deja de valer. */
    public String generarTokenLocal(String codigo, Long restauranteId, Long propietarioId) {
        return base(codigo, restauranteId, TipoToken.ADMIN, Duration.ofMillis(expirationMs)).claim(CLAIM_PROPIETARIO, propietarioId).compact();
    }

    private JwtBuilder base(String subject, Long restauranteId, TipoToken tipo, Duration vida) {
        Date ahora = new Date();
        return Jwts.builder()
                .subject(subject)
                .claim(CLAIM_RESTAURANTE, restauranteId)
                .claim(CLAIM_TIPO, tipo.name())
                .issuedAt(ahora)
                .expiration(new Date(ahora.getTime() + vida.toMillis()))
                .signWith(key);
    }

    /** @throws io.jsonwebtoken.JwtException si el token es inválido, está manipulado o ha caducado. */
    public Claims validar(String token) {
        return Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** @throws io.jsonwebtoken.JwtException si el token es inválido o no lleva restaurante. */
    public Long obtenerRestauranteId(Claims claims) {
        Long rid = claims.get(CLAIM_RESTAURANTE, Long.class);
        if (rid == null) throw new io.jsonwebtoken.MalformedJwtException("Token sin restaurante");
        return rid;
    }

    /**
     * Los tokens emitidos antes de existir "typ" son del restaurante, es decir, ADMIN.
     * Todos llevan restaurante salvo los de PLATAFORMA y PROPIETARIO.
     */
    public Sesion leerSesion(Claims claims) {
        String typ = claims.get(CLAIM_TIPO, String.class);
        TipoToken tipo = typ == null ? TipoToken.ADMIN : TipoToken.valueOf(typ);
        String rol = claims.get(CLAIM_ROL, String.class);
        return new Sesion(claims.getSubject(),
                tipo == TipoToken.PLATAFORMA || tipo == TipoToken.PROPIETARIO ? null : obtenerRestauranteId(claims), tipo,
                claims.get(CLAIM_DISPOSITIVO, Long.class), claims.get(CLAIM_SERIE, String.class),
                claims.get(CLAIM_EMPLEADO, Long.class), claims.get(CLAIM_NOMBRE, String.class),
                rol == null ? null : RolEmpleado.valueOf(rol), claims.get(CLAIM_PROPIETARIO, Long.class));
    }
}
