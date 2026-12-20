package com.costasruben.ovellanegra.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Base64;
import java.util.Date;

@Service
public class JwtService {

    private static final String CLAIM_RESTAURANTE = "rid";

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret}") String secret, @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret));
        this.expirationMs = expirationMs;
    }

    /** El subject es el código del restaurante; la claim "rid" su id, que fija el tenant de cada petición. */
    public String generarToken(String subject, Long restauranteId) {
        Date ahora = new Date();
        return Jwts.builder()
                .subject(subject)
                .claim(CLAIM_RESTAURANTE, restauranteId)
                .issuedAt(ahora)
                .expiration(new Date(ahora.getTime() + expirationMs))
                .signWith(key)
                .compact();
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
}
