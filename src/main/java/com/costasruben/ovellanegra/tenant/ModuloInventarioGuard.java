package com.costasruben.ovellanegra.tenant;

import com.costasruben.ovellanegra.exception.ModuloDeshabilitadoException;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import org.springframework.stereotype.Component;

/** El inventario es un módulo contratable por restaurante: comprueba el flag del tenant actual. */
@Component
public class ModuloInventarioGuard {

    private final RestauranteRepository restauranteRepository;

    public ModuloInventarioGuard(RestauranteRepository restauranteRepository) {
        this.restauranteRepository = restauranteRepository;
    }

    public boolean habilitado() {
        Long id = TenantContext.get();
        return id != null && restauranteRepository.findById(id)
                .map(r -> r.isInventarioHabilitado()).orElse(false);
    }

    public void exigirHabilitado() {
        if (!habilitado()) throw new ModuloDeshabilitadoException("El módulo de inventario no está activo para este restaurante.");
    }
}
