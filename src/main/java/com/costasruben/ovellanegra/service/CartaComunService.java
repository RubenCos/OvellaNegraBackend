package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Un local que sigue la carta o el diseño de otro del mismo dueño, el modelo. Cada local tiene sus propios platos,
 * enlazados con los del modelo ({@code origenId}), y tras cada cambio del modelo se vuelven a igualar.
 * <p>
 * Lo del día no se comparte nunca: raciones, agotados, sugerencias, menús del día, inventario y recetas son de cada
 * local, y vender en uno no descuenta nada en el otro.
 */
@Service
public class CartaComunService {

    /** Un restaurante ha cambiado su carta o su diseño (no lo del día). */
    public record Cambio(Long restauranteId) {
        public static Cambio aqui() {
            return new Cambio(TenantContext.requerido());
        }
    }

    private record Modelo(Restaurante local, List<Plato> platos, Set<Long> todos, List<GrupoOpciones> grupos) {}

    private static final Logger log = LoggerFactory.getLogger(CartaComunService.class);

    private final RestauranteRepository restaurantes;
    private final PlatoRepository platos;
    private final GrupoOpcionesRepository grupos;
    private final MenuPlatoRepository menuPlatos;
    private final LineaComandaRepository lineas;
    private final TenantRunner tenantRunner;
    private final TiempoRealPublisher tiempoReal;
    private final JsonMapper json;

    public CartaComunService(RestauranteRepository restaurantes, PlatoRepository platos, GrupoOpcionesRepository grupos,
                             MenuPlatoRepository menuPlatos, LineaComandaRepository lineas, TenantRunner tenantRunner,
                             TiempoRealPublisher tiempoReal, JsonMapper json) {
        this.restaurantes = restaurantes;
        this.platos = platos;
        this.grupos = grupos;
        this.menuPlatos = menuPlatos;
        this.lineas = lineas;
        this.tenantRunner = tenantRunner;
        this.tiempoReal = tiempoReal;
        this.json = json;
    }

    // ── Cuándo se iguala ────────────────────────────────────────

    /** Después del commit del modelo. Si un local falla, el cambio del modelo ya está hecho: se reintenta luego. */
    @TransactionalEventListener(fallbackExecution = true)
    public void alCambiar(Cambio cambio) {
        restaurantes.findByModeloIdOrderByNombreAsc(cambio.restauranteId()).forEach(this::igualarSinFallar);
    }

    /** Repesca lo que no se pudo igualar en su momento. Si no hay nada distinto no escribe ni avisa. */
    @Scheduled(fixedDelayString = "${carta-comun.intervalo-ms:600000}", initialDelayString = "${carta-comun.espera-ms:60000}")
    public void repasar() {
        restaurantes.findByModeloIdIsNotNull().forEach(this::igualarSinFallar);
    }

    private void igualarSinFallar(Restaurante seguidor) {
        try {
            igualar(seguidor.getId());
        } catch (RuntimeException e) {
            log.error("No se ha podido igualar la carta del restaurante {}", seguidor.getId(), e);
        }
    }

    // ── Lo que decide el dueño ──────────────────────────────────

    public CartaComunResumenDto resumen(Long propietarioId, Long localId, Long modeloId) {
        exigirPareja(propietarioId, localId, modeloId);
        Modelo m = leer(modeloId);
        return tenantRunner.enTenant(localId, () -> {
            List<Plato> suyos = platos.findAllConAlergenos().stream().filter(CartaComunService::comun).toList();
            Map<String, Plato> porNombre = porNombre(suyos.stream(), Plato::getNombre);
            List<Plato> coinciden = m.platos().stream().filter(p -> porNombre.containsKey(clave(p.getNombre()))).toList();
            Set<String> delModelo = m.platos().stream().map(p -> clave(p.getNombre())).collect(Collectors.toSet());
            return new CartaComunResumenDto(coinciden.stream().map(Plato::getNombre).toList(),
                    m.platos().stream().filter(p -> !porNombre.containsKey(clave(p.getNombre()))).map(Plato::getNombre).toList(),
                    suyos.stream().filter(p -> !delModelo.contains(clave(p.getNombre()))).map(Plato::getNombre).toList(),
                    (int) coinciden.stream().filter(p -> p.getPrecio().compareTo(porNombre.get(clave(p.getNombre())).getPrecio()) != 0).count());
        });
    }

    public void seguir(Long propietarioId, Long localId, SeguirModeloRequest req) {
        boolean sigue = req.modeloId() != null && (req.carta() || req.diseno());
        if (sigue) exigirPareja(propietarioId, localId, req.modeloId());
        else exigirSuyo(propietarioId, localId);
        tenantRunner.enTenant(localId, () -> {
            Restaurante r = restaurantes.bloquear(localId).orElseThrow();
            // Con otro modelo, o sin ninguno, los enlaces de antes no valen: se vuelve a emparejar por el nombre.
            if (r.isSigueCarta() && !(sigue && req.carta() && req.modeloId().equals(r.getModeloId()))) desenlazar();
            r.seguir(sigue ? req.modeloId() : null, req.carta(), req.diseno(), req.precios());
            return null;
        });
        if (sigue) igualar(localId);
    }

    /** Un local cambia de dueño: ni sigue a nadie del anterior ni nadie le sigue. Cada carta se queda como está. */
    void soltar(Restaurante r) {
        List<Restaurante> todos = new ArrayList<>(restaurantes.findByModeloIdOrderByNombreAsc(r.getId()));
        if (r.getModeloId() != null) todos.add(r);
        for (Restaurante x : todos) {
            x.seguir(null, false, false, false);
            tenantRunner.enTenant(x.getId(), () -> { desenlazar(); return null; });
        }
    }

    private void desenlazar() {
        platos.findAll().forEach(p -> p.setOrigenId(null));
        grupos.todos().forEach(g -> {
            g.setOrigenId(null);
            g.getOpciones().forEach(o -> o.setOrigenId(null));
        });
    }

    private void exigirPareja(Long propietarioId, Long localId, Long modeloId) {
        Restaurante modelo = exigirSuyo(propietarioId, modeloId), local = exigirSuyo(propietarioId, localId);
        if (localId.equals(modeloId)) throw new RestauranteException("Un local no puede seguirse a sí mismo.");
        // Sin cadenas: quien manda en la carta tiene que verse de un vistazo.
        if (modelo.getModeloId() != null)
            throw new RestauranteException(modelo.getNombre() + " ya sigue a otro local. Elige ese como modelo.");
        if (!restaurantes.findByModeloIdOrderByNombreAsc(localId).isEmpty())
            throw new RestauranteException(local.getNombre() + " es el modelo de otros locales: no puede seguir a otro.");
    }

    private Restaurante exigirSuyo(Long propietarioId, Long id) {
        return restaurantes.findById(id).filter(r -> propietarioId.equals(r.getPropietarioId()))
                .orElseThrow(() -> new EntityNotFoundException("Establecimiento no encontrado"));
    }

    // ── Desde el backoffice de un local ─────────────────────────

    public ModeloDto deEsteLocal() {
        Restaurante r = restaurantes.findById(TenantContext.requerido()).orElseThrow();
        return new ModeloDto(r.getModeloId() == null ? null : restaurantes.findById(r.getModeloId()).map(Restaurante::getNombre).orElse(null),
                r.isSigueCarta(), r.isSigueDiseno(), r.isSiguePrecios(),
                restaurantes.findByModeloIdOrderByNombreAsc(r.getId()).stream().map(Restaurante::getNombre).toList());
    }

    /** Si los precios de lo que es común los pone el modelo. */
    public boolean preciosDelModelo() {
        return restaurantes.findById(TenantContext.requerido()).map(Restaurante::isSiguePrecios).orElse(false);
    }

    /** Las secciones que se guardan en un local que sigue la carta: las del modelo, con sus platos propios donde los ponga. */
    List<SeccionCartaDto> secciones(Restaurante local, List<SeccionCartaDto> pedidas) {
        Modelo m = leer(local.getModeloId());
        Map<Long, Long> suyo = platos.findAll().stream().filter(p -> p.getOrigenId() != null).collect(Collectors.toMap(Plato::getOrigenId, Plato::getId, (a, b) -> a));
        return mezclar(delLocal(m.local()), pedidas, suyo);
    }

    // ── Igualar ─────────────────────────────────────────────────

    /** Lo que ha cambiado: si no es nada, no se avisa a los TPV para que no recarguen la carta en balde. */
    private static final class Cambios {
        private boolean hay;

        private <T> void pon(T actual, T nuevo, Consumer<T> donde) {
            boolean igual = actual instanceof BigDecimal a && nuevo instanceof BigDecimal b ? a.compareTo(b) == 0 : Objects.equals(actual, nuevo);
            if (igual) return;
            donde.accept(nuevo);
            hay = true;
        }
    }

    void igualar(Long seguidorId) {
        tenantRunner.enTenant(seguidorId, () -> {
            // El bloqueo va antes de leer el modelo: de dos cambios seguidos, el último en aplicarse lee lo último.
            Restaurante r = restaurantes.bloquear(seguidorId).orElseThrow();
            if (r.getModeloId() == null) return null;
            Modelo m = leer(r.getModeloId());
            Cambios c = new Cambios();
            if (r.isSigueDiseno()) diseno(r, m.local(), c);
            if (r.isSigueCarta()) carta(r, m, c);
            if (c.hay) tiempoReal.carta();
            return null;
        });
    }

    /** En su propia transacción, así que lee lo último que haya guardado el modelo. */
    private Modelo leer(Long modeloId) {
        return tenantRunner.enTenant(modeloId, () -> {
            List<Plato> todos = platos.findAllConAlergenos();
            List<Plato> comunes = todos.stream().filter(CartaComunService::comun).sorted(Comparator.comparing(Plato::getId)).toList();
            comunes.forEach(p -> p.getGrupoIds().size()); // se usan con la sesión ya cerrada
            return new Modelo(restaurantes.findById(modeloId).orElseThrow(), comunes,
                    todos.stream().map(Plato::getId).collect(Collectors.toSet()), grupos.todos());
        });
    }

    /** Lo que cada local decide para hoy no es de la carta común: sugerencias, menús y lo que solo va dentro de ellos. */
    private static boolean comun(Plato p) {
        return p.getCategoria() != CategoriaPlato.MENU && p.getCategoria() != CategoriaPlato.SUGERENCIA && !p.getSoloMenu();
    }

    private static void diseno(Restaurante r, Restaurante m, Cambios c) {
        Diseno a = r.getDiseno(), b = m.getDiseno();
        c.pon(r.getColor(), m.getColor(), x -> r.cambiarMarca(r.getNombre(), r.getLogoUrl(), x));
        c.pon(r.getLogoUrl(), m.getLogoUrl(), x -> r.cambiarMarca(r.getNombre(), x, r.getColor()));
        c.pon(a, a.conAspectoDe(b), r::setDiseno);
    }

    private void carta(Restaurante r, Modelo m, Cambios c) {
        boolean precios = r.isSiguePrecios();
        Map<Long, Long> grupoDe = grupos(m, precios, c);

        List<Plato> suyos = platos.findAllConAlergenos();
        Map<Long, Plato> porOrigen = suyos.stream().filter(p -> p.getOrigenId() != null).collect(Collectors.toMap(Plato::getOrigenId, Function.identity(), (a, b) -> a));
        Map<String, Plato> porNombre = porNombre(suyos.stream().filter(p -> p.getOrigenId() == null && comun(p)), Plato::getNombre);
        Set<Long> gruposPropios = grupos.todos().stream().filter(g -> g.getOrigenId() == null).map(GrupoOpciones::getId).collect(Collectors.toSet());
        Map<Long, Long> platoDe = new HashMap<>();
        for (Plato del : m.platos()) {
            Plato p = porOrigen.remove(del.getId());
            if (p == null) p = porNombre.remove(clave(del.getNombre()));
            boolean nuevo = p == null;
            if (nuevo) {
                p = Plato.builder().precio(del.getPrecio()).precioMediaRacion(del.getPrecioMediaRacion()).accesoDirecto(del.getAccesoDirecto())
                        // Agotado hoy allí no es agotado aquí; retirado de la carta, sí.
                        .disponible(del.getDisponible() || del.getRacionesDisponibles() != null).build();
                c.hay = true;
            }
            Plato s = p;
            c.pon(s.getOrigenId(), del.getId(), s::setOrigenId);
            c.pon(s.getNombre(), del.getNombre(), s::setNombre);
            c.pon(s.getDescripcion(), del.getDescripcion(), s::setDescripcion);
            c.pon(s.getCategoria(), del.getCategoria(), s::setCategoria);
            c.pon(s.getImagenUrl(), del.getImagenUrl(), s::setImagenUrl);
            c.pon(s.getSubcategoria(), del.getSubcategoria(), s::setSubcategoria);
            c.pon(s.getDeLaCasa(), del.getDeLaCasa(), s::setDeLaCasa);
            c.pon(s.getHistoria(), del.getHistoria(), s::setHistoria);
            c.pon(s.getMaridaje(), del.getMaridaje(), s::setMaridaje);
            c.pon(s.getResponsable(), del.getResponsable(), s::setResponsable);
            c.pon(Set.copyOf(s.getAlergenos()), Set.copyOf(del.getAlergenos()), x -> s.setAlergenos(new HashSet<>(x)));
            c.pon(s.getPermiteMediaRacion(), del.getPermiteMediaRacion(), s::setPermiteMediaRacion);
            if (precios) c.pon(s.getPrecio(), del.getPrecio(), s::setPrecio);
            if (precios || s.getPrecioMediaRacion() == null) c.pon(s.getPrecioMediaRacion(), del.getPrecioMediaRacion(), s::setPrecioMediaRacion);
            Set<Long> extras = del.getGrupoIds().stream().map(grupoDe::get).filter(Objects::nonNull).collect(Collectors.toSet());
            s.getGrupoIds().stream().filter(gruposPropios::contains).forEach(extras::add);
            c.pon(Set.copyOf(s.getGrupoIds()), Set.copyOf(extras), x -> s.setGrupoIds(new HashSet<>(x)));
            platoDe.put(del.getId(), nuevo ? platos.save(s).getId() : s.getId());
        }
        for (Plato huerfano : porOrigen.values()) {
            c.hay = true;
            // Si el modelo lo ha pasado a sus sugerencias o a un menú, aquí se queda como propio.
            if (m.todos().contains(huerfano.getOrigenId())) huerfano.setOrigenId(null);
            else retirar(huerfano);
        }
        CartaPropiaDto actual = leer(r);
        List<SeccionCartaDto> antes = actual == null ? null : actual.secciones();
        c.pon(antes, mezclar(delLocal(m.local()), antes, platoDe), x -> r.setCartaPropia(escribir(x, actual)));
    }

    /** El modelo lo ha borrado. Aquí puede salir en facturas, en un menú o en el inventario: entonces solo se deja de vender. */
    private void retirar(Plato p) {
        if (p.getIngredientes().isEmpty() && !lineas.existsByPlatoId(p.getId()) && menuPlatos.findFirstByPlatoId(p.getId()).isEmpty()) {
            platos.delete(p);
            return;
        }
        p.setOrigenId(null);
        p.setSugerencia(false);
        p.setSugerenciaSoloHoy(false);
        p.setRacionesDisponibles(null);
        p.setRacionesHabituales(null); // si no, volvería solo a la mañana siguiente
        p.setDisponible(false);
    }

    /** @return por cada grupo del modelo, el de este local */
    private Map<Long, Long> grupos(Modelo m, boolean precios, Cambios c) {
        List<GrupoOpciones> suyos = grupos.todos();
        Map<Long, GrupoOpciones> porOrigen = suyos.stream().filter(g -> g.getOrigenId() != null).collect(Collectors.toMap(GrupoOpciones::getOrigenId, Function.identity(), (a, b) -> a));
        Map<String, GrupoOpciones> porNombre = porNombre(suyos.stream().filter(g -> g.getOrigenId() == null), GrupoOpciones::getNombre);
        Map<Long, Long> grupoDe = new HashMap<>();
        for (GrupoOpciones del : m.grupos()) {
            GrupoOpciones g = porOrigen.remove(del.getId());
            if (g == null) g = porNombre.remove(clave(del.getNombre()));
            if (g == null) g = new GrupoOpciones();
            GrupoOpciones s = g;
            c.pon(s.getOrigenId(), del.getId(), s::setOrigenId);
            c.pon(List.of(s.getNombre() == null ? "" : s.getNombre(), s.getMinimo(), s.getMaximo(), s.isParaTodos(), s.getOrden()),
                    List.of(del.getNombre(), del.getMinimo(), del.getMaximo(), del.isParaTodos(), del.getOrden()),
                    x -> s.cambiar(del.getNombre(), del.getMinimo(), del.getMaximo(), del.isParaTodos(), del.getOrden()));
            opciones(s, del, precios, c);
            grupoDe.put(del.getId(), grupos.saveAndFlush(s).getId());
        }
        for (GrupoOpciones huerfano : porOrigen.values()) {
            platos.conGrupo(huerfano.getId()).forEach(p -> p.getGrupoIds().remove(huerfano.getId()));
            grupos.delete(huerfano);
            c.hay = true;
        }
        return grupoDe;
    }

    private static void opciones(GrupoOpciones s, GrupoOpciones del, boolean precios, Cambios c) {
        Map<String, Opcion> porNombre = porNombre(s.getOpciones().stream().filter(o -> o.getOrigenId() == null), Opcion::getNombre);
        Set<Long> siguen = new HashSet<>();
        for (Opcion d : del.getOpciones()) {
            siguen.add(d.getId());
            Opcion o = s.getOpciones().stream().filter(x -> d.getId().equals(x.getOrigenId())).findFirst().orElseGet(() -> porNombre.get(clave(d.getNombre())));
            if (o == null) {
                o = new Opcion(s);
                o.cambiar(d.getNombre(), d.getSuplemento(), d.isDisponible(), d.getOrden());
                s.getOpciones().add(o);
                c.hay = true;
            }
            Opcion x = o;
            c.pon(x.getOrigenId(), d.getId(), x::setOrigenId);
            // Si hoy queda o no queda es de cada local.
            BigDecimal suplemento = precios ? d.getSuplemento() : x.getSuplemento();
            c.pon(List.of(x.getNombre(), x.getOrden()), List.of(d.getNombre(), d.getOrden()), n -> x.cambiar(d.getNombre(), x.getSuplemento(), x.isDisponible(), d.getOrden()));
            c.pon(x.getSuplemento(), suplemento, n -> x.cambiar(x.getNombre(), n, x.isDisponible(), x.getOrden()));
        }
        if (s.getOpciones().removeIf(o -> o.getOrigenId() != null && !siguen.contains(o.getOrigenId()))) c.hay = true;
    }

    // ── Secciones ───────────────────────────────────────────────

    /**
     * Las secciones del modelo con los platos de aquí, más los propios donde ya los tuviera el local. Las que solo son
     * del local se quedan si llevan alguno propio. Null si el modelo usa las de siempre.
     */
    static List<SeccionCartaDto> mezclar(List<SeccionCartaDto> delModelo, List<SeccionCartaDto> delLocal, Map<Long, Long> platoDe) {
        if (delModelo == null || delModelo.isEmpty()) return null;
        Set<Long> comunes = new HashSet<>(platoDe.values());
        Map<String, List<Long>> propios = new LinkedHashMap<>();
        for (SeccionCartaDto s : delLocal == null ? List.<SeccionCartaDto>of() : delLocal)
            propios.put(s.id(), s.platoIds().stream().filter(id -> !comunes.contains(id)).toList());
        List<SeccionCartaDto> todas = new ArrayList<>();
        for (SeccionCartaDto s : delModelo) {
            List<Long> ids = s.platoIds().stream().map(platoDe::get).filter(Objects::nonNull).collect(Collectors.toCollection(ArrayList::new));
            ids.addAll(propios.getOrDefault(s.id(), List.of()));
            todas.add(new SeccionCartaDto(s.id(), s.nombre(), s.nota(), s.estilo(), ids));
        }
        Set<String> suyas = delModelo.stream().map(SeccionCartaDto::id).collect(Collectors.toSet());
        for (SeccionCartaDto s : delLocal == null ? List.<SeccionCartaDto>of() : delLocal)
            if (!suyas.contains(s.id()) && !propios.get(s.id()).isEmpty())
                todas.add(new SeccionCartaDto(s.id(), s.nombre(), s.nota(), s.estilo(), propios.get(s.id())));
        return todas;
    }

    private CartaPropiaDto leer(Restaurante r) {
        return r.getCartaPropia() == null ? null : json.readValue(r.getCartaPropia(), CartaPropiaDto.class);
    }

    private List<SeccionCartaDto> delLocal(Restaurante r) {
        CartaPropiaDto carta = leer(r);
        return carta == null ? null : carta.secciones();
    }

    private String escribir(List<SeccionCartaDto> secciones, CartaPropiaDto actual) {
        String sugerencias = actual == null ? null : actual.nombreSugerencias();
        CasaDto casa = actual == null ? null : actual.casa();
        return secciones == null && sugerencias == null && casa == null ? null : json.writeValueAsString(new CartaPropiaDto(secciones, sugerencias, casa));
    }

    private static <T> Map<String, T> porNombre(java.util.stream.Stream<T> cosas, Function<T, String> nombre) {
        return cosas.collect(Collectors.toMap(x -> clave(nombre.apply(x)), Function.identity(), (a, b) -> a, HashMap::new));
    }

    /** «Hamburguesa  Clásica» y «hamburguesa clasica» son el mismo plato. */
    private static String clave(String nombre) {
        return Normalizer.normalize(nombre, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
    }
}
