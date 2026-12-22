package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.DisenoDto;
import com.costasruben.ovellanegra.dto.MarcaDto;
import com.costasruben.ovellanegra.dto.MarcaRequest;
import com.costasruben.ovellanegra.entities.Diseno;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstiloPlatos;
import com.costasruben.ovellanegra.enums.TemaCarta;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nombre, logo, color y diseño del restaurante de la petición. */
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
        if (req.diseno() != null) r.setDiseno(diseno(req.diseno()));
        return dto(r);
    }

    private Restaurante actual() {
        return restaurantes.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private static MarcaDto dto(Restaurante r) {
        Diseno d = r.getDiseno();
        return new MarcaDto(r.getNombre(), r.getLogoUrl(), r.getColor(), new DisenoDto(d.tema(), d.colorFondo(), d.letra(),
                d.portadaUrl(), d.estiloPlatos(), d.bienvenida(), d.telefono(), d.web(), d.instagram(), d.textoCartel(), d.pieTicket()));
    }

    private static Diseno diseno(DisenoDto d) {
        return new Diseno(d.tema() == null ? TemaCarta.CLASICO : d.tema(), d.colorFondo(), d.letra(), Imagenes.propia(d.portadaUrl()),
                d.estiloPlatos() == null ? EstiloPlatos.LISTA : d.estiloPlatos(), texto(d.bienvenida()), texto(d.telefono()),
                d.web(), d.instagram(), texto(d.textoCartel()), texto(d.pieTicket()));
    }

    private static String texto(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
