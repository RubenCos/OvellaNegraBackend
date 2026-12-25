package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.entities.Propietario;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.DispositivoRepository;
import com.costasruben.ovellanegra.repository.PropietarioRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * ¿Sigue activo el restaurante (o el dispositivo) de un token? Se pregunta en cada
 * petición, así que la respuesta se guarda {@link #TTL} para no consultar MySQL cada vez.
 * Suspender o revocar invalida la entrada al momento (una sola instancia de la app).
 */
@Component
public class EstadoAccesoCache {

    static final Duration TTL = Duration.ofSeconds(30);

    private record Entrada(boolean activo, long caduca) {}

    private final Map<String, Entrada> entradas = new ConcurrentHashMap<>();
    private final RestauranteRepository restauranteRepository;
    private final DispositivoRepository dispositivoRepository;
    private final PropietarioRepository propietarioRepository;
    private final TenantRunner tenantRunner;
    private final LongSupplier reloj;

    @Autowired
    public EstadoAccesoCache(RestauranteRepository restauranteRepository, DispositivoRepository dispositivoRepository,
                             PropietarioRepository propietarioRepository, TenantRunner tenantRunner) {
        this(restauranteRepository, dispositivoRepository, propietarioRepository, tenantRunner, System::currentTimeMillis);
    }

    EstadoAccesoCache(RestauranteRepository restauranteRepository, DispositivoRepository dispositivoRepository,
                      PropietarioRepository propietarioRepository, TenantRunner tenantRunner, LongSupplier reloj) {
        this.restauranteRepository = restauranteRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.propietarioRepository = propietarioRepository;
        this.tenantRunner = tenantRunner;
        this.reloj = reloj;
    }

    public boolean restauranteActivo(Long restauranteId) {
        return consultar("R" + restauranteId,
                () -> restauranteRepository.findById(restauranteId).map(Restaurante::isActivo).orElse(false));
    }

    public boolean dispositivoActivo(Long restauranteId, Long dispositivoId) {
        return consultar("D" + dispositivoId, () -> tenantRunner.enTenant(restauranteId,
                () -> dispositivoRepository.findById(dispositivoId).map(Dispositivo::isActivo).orElse(false)));
    }

    /** El dueño sigue de alta y, si está dentro de un local, ese local sigue siendo suyo. */
    public boolean propietarioVigente(Long propietarioId, Long restauranteId) {
        return consultar("P" + propietarioId + ":" + restauranteId,
                () -> propietarioRepository.findById(propietarioId).map(Propietario::isActivo).orElse(false)
                        && (restauranteId == null || restauranteRepository.existsByIdAndPropietarioId(restauranteId, propietarioId)));
    }

    public void invalidarPropietario(Long propietarioId) {
        entradas.keySet().removeIf(k -> k.startsWith("P" + propietarioId + ":"));
    }

    public void invalidarRestaurante(Long restauranteId) { entradas.remove("R" + restauranteId); }

    public void invalidarDispositivo(Long dispositivoId) { entradas.remove("D" + dispositivoId); }

    private boolean consultar(String clave, Supplier<Boolean> leer) {
        long ahora = reloj.getAsLong();
        Entrada e = entradas.get(clave);
        if (e == null || e.caduca() <= ahora) {
            e = new Entrada(leer.get(), ahora + TTL.toMillis());
            entradas.put(clave, e);
        }
        return e.activo();
    }
}
