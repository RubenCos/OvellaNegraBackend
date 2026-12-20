package com.costasruben.ovellanegra.controller;

import com.costasruben.ovellanegra.dto.CrearRestauranteRequest;
import com.costasruben.ovellanegra.dto.RestauranteDto;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.service.ZonaService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Administración de la plataforma SaaS (alta de restaurantes). Protegido con la cabecera X-Platform-Key. */
@RestController
@RequestMapping("/api/plataforma")
public class PlataformaController {

    private final RestauranteRepository restauranteRepository;
    private final PasswordEncoder passwordEncoder;
    private final ZonaService zonaService;
    private final String apiKey;

    public PlataformaController(RestauranteRepository restauranteRepository, PasswordEncoder passwordEncoder,
                                ZonaService zonaService, @Value("${plataforma.api-key}") String apiKey) {
        this.restauranteRepository = restauranteRepository;
        this.passwordEncoder = passwordEncoder;
        this.zonaService = zonaService;
        this.apiKey = apiKey;
    }

    @PostMapping("/restaurantes")
    @ResponseStatus(HttpStatus.CREATED)
    public RestauranteDto crear(@RequestHeader(value = "X-Platform-Key", required = false) String clave,
                                @Valid @RequestBody CrearRestauranteRequest req) {
        if (clave == null || apiKey.isBlank() || !MessageDigest.isEqual(
                clave.getBytes(StandardCharsets.UTF_8), apiKey.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Clave de plataforma inválida");
        }
        if (restauranteRepository.existsBySlug(req.slug()))
            throw new RestauranteException("Ya existe un restaurante con el slug '" + req.slug() + "'.");
        if (restauranteRepository.existsByCodigoIgnoreCase(req.codigo()))
            throw new RestauranteException("Ya existe un restaurante con el código '" + req.codigo() + "'.");

        Restaurante r = new Restaurante(req.nombre(), req.slug(), req.codigo().toUpperCase(),
                passwordEncoder.encode(req.pin()), req.inventarioHabilitado());
        Restaurante creado = restauranteRepository.save(r);
        zonaService.crearZonaPorDefecto(creado.getId());
        return RestauranteDto.of(creado);
    }
}
