package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.LoginRequest;
import com.costasruben.ovellanegra.dto.LoginResponse;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

/** Login por restaurante: todo el personal de un restaurante entra con su código + PIN. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final RestauranteRepository restauranteRepository;

    public AuthController(JwtService jwtService, PasswordEncoder passwordEncoder, RestauranteRepository restauranteRepository) {
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.restauranteRepository = restauranteRepository;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        return restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue(request.getCodigo())
                .filter(r -> passwordEncoder.matches(request.getPin(), r.getPinHash()))
                .<ResponseEntity<?>>map(r -> ResponseEntity.ok(new LoginResponse(
                        jwtService.generarToken(r.getCodigo(), r.getId()), r.getCodigo(), r.getSlug())))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                        "timestamp", LocalDateTime.now().toString(),
                        "error", "Código o PIN incorrectos")));
    }
}
