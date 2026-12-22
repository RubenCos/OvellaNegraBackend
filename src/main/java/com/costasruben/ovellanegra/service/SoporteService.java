package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.AccesoSoporteDto;
import com.costasruben.ovellanegra.dto.CodigoSoporteDto;
import com.costasruben.ovellanegra.dto.LoginResponse;
import com.costasruben.ovellanegra.entities.AccesoSoporte;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.AccesoSoporteRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entrar a ayudar en el backoffice de un restaurante sin saber su PIN. La plataforma y el backoffice son webs
 * distintas: entre una y otra viaja un código de un solo uso y nunca un token.
 */
@Service
public class SoporteService {

    static final Duration VIDA_CODIGO = Duration.ofSeconds(60);

    private record Pase(Long restauranteId, String usuario, Instant caduca) {}

    private final RestauranteRepository restaurantes;
    private final AccesoSoporteRepository accesos;
    private final JwtService jwtService;
    private final TenantRunner tenantRunner;
    private final SecureRandom azar = new SecureRandom();
    // En memoria: duran un minuto y, si el servidor se reinicia, se pide otro.
    private final Map<String, Pase> pases = new ConcurrentHashMap<>();
    Clock reloj = Clock.systemUTC();

    public SoporteService(RestauranteRepository restaurantes, AccesoSoporteRepository accesos, JwtService jwtService,
                          TenantRunner tenantRunner) {
        this.restaurantes = restaurantes;
        this.accesos = accesos;
        this.jwtService = jwtService;
        this.tenantRunner = tenantRunner;
    }

    public CodigoSoporteDto crearCodigo(Long restauranteId, String usuario) {
        Restaurante r = restaurantes.findById(restauranteId)
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado: " + restauranteId));
        if (!r.isActivo()) throw new RestauranteException("Está suspendido: reactívalo para poder entrar.");
        Instant ahora = reloj.instant();
        pases.values().removeIf(p -> p.caduca().isBefore(ahora));
        byte[] bytes = new byte[32];
        azar.nextBytes(bytes);
        String codigo = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        pases.put(codigo, new Pase(restauranteId, usuario, ahora.plus(VIDA_CODIGO)));
        return new CodigoSoporteDto(codigo);
    }

    /** Cambia el código por una sesión de una hora. Se apunta antes de entregarla: sin registro no se entra. */
    public LoginResponse canjear(String codigo) {
        Pase pase = pases.remove(codigo);
        if (pase == null || pase.caduca().isBefore(reloj.instant())) throw caducado();
        Restaurante r = restaurantes.findById(pase.restauranteId()).filter(Restaurante::isActivo).orElseThrow(SoporteService::caducado);
        tenantRunner.enTenant(r.getId(), () -> accesos.save(new AccesoSoporte(pase.usuario())));
        return new LoginResponse(jwtService.generarTokenSoporte(r.getCodigo(), r.getId()), r.getCodigo(), r.getSlug());
    }

    /** Los últimos accesos al restaurante de la petición, para que el dueño los vea. */
    @Transactional(readOnly = true)
    public List<AccesoSoporteDto> ultimos() {
        return accesos.findTop20ByOrderByFechaDescIdDesc().stream()
                .map(a -> new AccesoSoporteDto(a.getUsuario(), a.getFecha())).toList();
    }

    private static ResponseStatusException caducado() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Este acceso ya no vale. Ábrelo otra vez desde la plataforma.");
    }
}
