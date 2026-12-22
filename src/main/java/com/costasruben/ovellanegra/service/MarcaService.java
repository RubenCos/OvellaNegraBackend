package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MarcaDto;
import com.costasruben.ovellanegra.dto.MarcaRequest;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nombre, logo y color del restaurante de la petición. */
@Service
public class MarcaService {

    private final RestauranteRepository restaurantes;

    public MarcaService(RestauranteRepository restaurantes) {
        this.restaurantes = restaurantes;
    }

    @Transactional(readOnly = true)
    public MarcaDto obtener() {
        return dto(actual());
    }

    @Transactional
    public MarcaDto guardar(MarcaRequest req) {
        Restaurante r = actual();
        r.cambiarMarca(req.nombre().trim(), Imagenes.propia(req.logoUrl()), req.color());
        return dto(r);
    }

    private Restaurante actual() {
        return restaurantes.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private static MarcaDto dto(Restaurante r) {
        return new MarcaDto(r.getNombre(), r.getLogoUrl(), r.getColor());
    }
}
