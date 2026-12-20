package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Primer arranque: si no hay ningún restaurante, crea el original con el código
 * y PIN de env.properties, para que el login de siempre siga funcionando.
 */
@Component
public class RestauranteSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RestauranteSeeder.class);

    private final RestauranteRepository restauranteRepository;
    private final String codigo;
    private final String pinHash;

    public RestauranteSeeder(RestauranteRepository restauranteRepository,
                             @Value("${restaurante.codigo:}") String codigo,
                             @Value("${restaurante.pin-hash:}") String pinHash) {
        this.restauranteRepository = restauranteRepository;
        this.codigo = codigo;
        this.pinHash = pinHash;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (restauranteRepository.count() > 0 || codigo.isBlank() || pinHash.isBlank()) return;
        Restaurante r = restauranteRepository.save(
                new Restaurante("Ovella Negra", "ovella-negra", codigo.toUpperCase(), pinHash, false));
        log.info("Restaurante inicial creado: id={} slug={}", r.getId(), r.getSlug());
    }
}
