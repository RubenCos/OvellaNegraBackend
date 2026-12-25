package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.CartaPropiaDto;
import com.costasruben.ovellanegra.dto.CasaDto;
import com.costasruben.ovellanegra.dto.DisenoDto;
import com.costasruben.ovellanegra.dto.MarcaDto;
import com.costasruben.ovellanegra.dto.MarcaRequest;
import com.costasruben.ovellanegra.dto.SeccionCartaDto;
import com.costasruben.ovellanegra.entities.Diseno;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstiloPlatos;
import com.costasruben.ovellanegra.enums.TemaCarta;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.stream.Stream;

/** Nombre, logo, color, diseño y carta propia del restaurante de la petición. */
@Service
public class MarcaService {

    private final RestauranteRepository restaurantes;
    private final JsonMapper json;
    private final CartaComunService cartaComun;
    private final ApplicationEventPublisher eventos;

    public MarcaService(RestauranteRepository restaurantes, JsonMapper json, CartaComunService cartaComun, ApplicationEventPublisher eventos) {
        this.restaurantes = restaurantes;
        this.json = json;
        this.cartaComun = cartaComun;
        this.eventos = eventos;
    }

    @Transactional(readOnly = true)
    public MarcaDto obtener() {
        return dto(actual());
    }

    @Transactional
    public MarcaDto guardar(MarcaRequest req) {
        Restaurante r = restaurantes.bloquear(TenantContext.requerido()).orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
        // El aspecto que viene de otro local no se cambia desde este; los textos y el contacto, sí.
        if (r.isSigueDiseno()) r.cambiarMarca(req.nombre().trim(), r.getLogoUrl(), r.getColor());
        else r.cambiarMarca(req.nombre().trim(), imagen(req.logoUrl(), r.getLogoUrl()), req.color());
        if (req.diseno() != null) {
            Diseno nuevo = diseno(req.diseno(), r.getDiseno().portadaUrl(), r.isSigueDiseno());
            r.setDiseno(r.isSigueDiseno() ? nuevo.conAspectoDe(r.getDiseno()) : nuevo);
        }
        if (req.carta() != null) {
            CartaPropiaDto carta = carta(r.isSigueCarta()
                    ? new CartaPropiaDto(cartaComun.secciones(r, req.carta().secciones()), req.carta().nombreSugerencias(), req.carta().casa()) : req.carta());
            r.setCartaPropia(carta == null ? null : json.writeValueAsString(carta));
        }
        eventos.publishEvent(CartaComunService.Cambio.aqui());
        return dto(r);
    }

    /** La que ya tenía vale aunque sea de la carpeta de otro local: la heredó cuando seguía su diseño. */
    private static String imagen(String nueva, String actual) {
        return nueva != null && nueva.equals(actual) ? actual : Imagenes.propia(nueva);
    }

    private Restaurante actual() {
        return restaurantes.findById(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    private MarcaDto dto(Restaurante r) {
        Diseno d = r.getDiseno();
        return new MarcaDto(r.getNombre(), r.getLogoUrl(), r.getColor(), new DisenoDto(d.tema(), d.colorFondo(), d.letra(),
                d.portadaUrl(), d.estiloPlatos(), d.bienvenida(), d.telefono(), d.web(), d.instagram(), d.textoCartel(), d.pieTicket()),
                r.getCartaPropia() == null ? null : json.readValue(r.getCartaPropia(), CartaPropiaDto.class));
    }

    /** Null si no queda nada: el local vuelve a la carta de siempre. */
    private static CartaPropiaDto carta(CartaPropiaDto c) {
        List<SeccionCartaDto> secciones = c.secciones() == null || c.secciones().isEmpty() ? null : c.secciones().stream()
                .map(s -> new SeccionCartaDto(s.id(), s.nombre().strip(), texto(s.nota()), s.estilo(), s.platoIds())).toList();
        CasaDto casa = c.casa() == null ? null : new CasaDto(texto(c.casa().titulo()), texto(c.casa().texto()), texto(c.casa().firma()),
                Imagenes.propia(c.casa().fotoUrl()), texto(c.casa().horario()), texto(c.casa().direccion()));
        // El título solo no cuenta nada: sin lo demás, «La casa» no sale.
        if (casa != null && Stream.of(casa.texto(), casa.firma(), casa.fotoUrl(), casa.horario(), casa.direccion()).allMatch(t -> t == null)) casa = null;
        String sugerencias = texto(c.nombreSugerencias());
        return secciones == null && casa == null && sugerencias == null ? null : new CartaPropiaDto(secciones, sugerencias, casa);
    }

    private static Diseno diseno(DisenoDto d, String portada, boolean ajena) {
        return new Diseno(d.tema() == null ? TemaCarta.CLASICO : d.tema(), d.colorFondo(), d.letra(), ajena ? portada : imagen(d.portadaUrl(), portada),
                d.estiloPlatos() == null ? EstiloPlatos.LISTA : d.estiloPlatos(), texto(d.bienvenida()), texto(d.telefono()),
                d.web(), d.instagram(), texto(d.textoCartel()), texto(d.pieTicket()));
    }

    private static String texto(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
