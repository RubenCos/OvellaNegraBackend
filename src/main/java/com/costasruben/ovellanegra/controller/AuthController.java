package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.AccesoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Tres formas de entrar:
 * <ul>
 *   <li>{@code /login}: el restaurante con su código + PIN (backoffice).</li>
 *   <li>{@code /dispositivo}: registra un TPV o pantalla con las mismas credenciales, una sola vez.</li>
 *   <li>{@code /empleado}: un empleado con su PIN, desde un dispositivo registrado.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final RestauranteRepository restauranteRepository;
    private final AccesoService accesoService;

    public AuthController(JwtService jwtService, PasswordEncoder passwordEncoder,
                          RestauranteRepository restauranteRepository, AccesoService accesoService) {
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.restauranteRepository = restauranteRepository;
        this.accesoService = accesoService;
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

    @PostMapping("/dispositivo")
    @ResponseStatus(HttpStatus.CREATED)
    public DispositivoRegistradoDto registrarDispositivo(@Valid @RequestBody RegistrarDispositivoRequest request) {
        return accesoService.registrarDispositivo(request);
    }

    /** Solo con token de dispositivo (SecurityConfig). */
    @PostMapping("/empleado")
    public EmpleadoSesionDto entrarEmpleado(@AuthenticationPrincipal Sesion dispositivo,
                                            @Valid @RequestBody LoginEmpleadoRequest request) {
        return accesoService.entrarConPin(dispositivo, request);
    }
}
