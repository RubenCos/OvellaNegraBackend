package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.LoginRequest;
import com.costasruben.ovellanegra.dto.LoginResponse;
import com.costasruben.ovellanegra.security.JwtService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

/** Login único por restaurante: no hay cuentas individuales, todo el personal entra con el mismo código + PIN. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    @Value("${restaurante.codigo}")
    private String restauranteCodigo;

    @Value("${restaurante.pin-hash}")
    private String restaurantePinHash;

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        boolean valido = restauranteCodigo.equalsIgnoreCase(request.getCodigo())
                && passwordEncoder.matches(request.getPin(), restaurantePinHash);
        if (!valido) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "timestamp", LocalDateTime.now().toString(),
                    "error", "Código o PIN incorrectos"
            ));
        }
        return ResponseEntity.ok(new LoginResponse(jwtService.generarToken(restauranteCodigo), restauranteCodigo));
    }
}
