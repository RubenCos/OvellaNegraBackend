package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.GrupoOpcionesDto;
import com.costasruben.ovellanegra.dto.OpcionDto;
import com.costasruben.ovellanegra.entities.GrupoOpciones;
import com.costasruben.ovellanegra.entities.Opcion;
import com.costasruben.ovellanegra.entities.OpcionElegida;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.GrupoOpcionesRepository;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Extras y opciones de los platos: el dueño los define y al pedir se comprueban aquí. */
@Service
public class OpcionesService {

    private final GrupoOpcionesRepository grupos;
    private final PlatoRepository platos;
    private final CartaComunService cartaComun;
    private final ApplicationEventPublisher eventos;

    public OpcionesService(GrupoOpcionesRepository grupos, PlatoRepository platos, CartaComunService cartaComun,
                           ApplicationEventPublisher eventos) {
        this.grupos = grupos;
        this.platos = platos;
        this.cartaComun = cartaComun;
        this.eventos = eventos;
    }

    @Transactional(readOnly = true)
    public List<GrupoOpcionesDto> listar() {
        return grupos.todos().stream().map(OpcionesService::dto).toList();
    }

    @Transactional
    public GrupoOpcionesDto crear(GrupoOpcionesDto dto) {
        return guardar(new GrupoOpciones(), dto);
    }

    @Transactional
    public GrupoOpcionesDto modificar(Long id, GrupoOpcionesDto dto) {
        return guardar(grupo(id), dto);
    }

    /** Lo ya pedido lleva su copia: borrar un grupo no cambia ninguna comanda. */
    @Transactional
    public void borrar(Long id) {
        GrupoOpciones g = grupo(id);
        if (g.getOrigenId() != null) throw new RestauranteException("«" + g.getNombre() + "» es de la carta común: se quita en el local que hace de modelo.");
        platos.conGrupo(id).forEach(p -> p.getGrupoIds().remove(id));
        grupos.delete(g);
        eventos.publishEvent(CartaComunService.Cambio.aqui());
    }

    /** Los grupos que se asignan a un plato tienen que existir en este restaurante. */
    @Transactional(readOnly = true)
    public void exigirQueExistan(Set<Long> ids) {
        if (grupos.findAllById(ids).size() != ids.size())
            throw new RestauranteException("Alguno de los grupos de extras ya no existe: recarga la página.");
    }

    /**
     * Comprueba lo elegido para un plato y devuelve la copia que se guarda en la línea.
     *
     * @param sinConexion la comida ya salió: lo que falte o ya no exista se avisa, pero no se rechaza
     */
    @Transactional(readOnly = true)
    public List<OpcionElegida> elegir(Plato plato, List<Long> ids, boolean sinConexion, List<String> avisos) {
        List<GrupoOpciones> suyos = grupos.todos().stream()
                .filter(g -> g.isParaTodos() || plato.getGrupoIds().contains(g.getId())).toList();
        Map<Long, Opcion> porId = suyos.stream().flatMap(g -> g.getOpciones().stream())
                .collect(Collectors.toMap(Opcion::getId, Function.identity()));

        List<OpcionElegida> elegidas = new ArrayList<>();
        Map<Long, Integer> porGrupo = new HashMap<>();
        for (Long id : ids == null ? Set.<Long>of() : new LinkedHashSet<>(ids)) {
            Opcion o = porId.get(id);
            if (o == null || !o.isDisponible()) {
                String que = o == null ? "Un extra de '" + plato.getNombre() + "' ya no está en la carta"
                        : "'" + o.getNombre() + "' no está disponible ahora";
                if (!sinConexion) throw new RestauranteException(que + ".");
                avisos.add(que + ".");
                if (o == null) continue; // sin su nombre ni su precio no hay nada que apuntar
            }
            porGrupo.merge(o.getGrupo().getId(), 1, Integer::sum);
            elegidas.add(new OpcionElegida(o.getId(), o.getNombre(), o.getSuplemento()));
        }
        if (sinConexion) return elegidas;
        for (GrupoOpciones g : suyos) {
            int n = porGrupo.getOrDefault(g.getId(), 0);
            if (n < g.getMinimo())
                throw new RestauranteException("Falta elegir «" + g.getNombre() + "» en '" + plato.getNombre() + "'.");
            if (n > g.getMaximo())
                throw new RestauranteException("En «" + g.getNombre() + "» se eligen como mucho " + g.getMaximo() + ".");
        }
        return elegidas;
    }

    private GrupoOpcionesDto guardar(GrupoOpciones g, GrupoOpcionesDto dto) {
        long disponibles = dto.opciones().stream().filter(OpcionDto::disponible).count();
        if (dto.minimo() > dto.maximo())
            throw new RestauranteException("El mínimo no puede ser mayor que el máximo.");
        if (dto.minimo() > disponibles)
            throw new RestauranteException("Hay que elegir " + dto.minimo() + " y solo hay " + disponibles + " opciones disponibles.");
        if (dto.paraTodos() && dto.minimo() > 0)
            throw new RestauranteException("Un grupo para todos los platos no puede ser obligatorio.");
        if (g.getOrigenId() != null) return guardarComun(g, dto);
        g.cambiar(dto.nombre().trim(), dto.minimo(), dto.maximo(), dto.paraTodos(), dto.orden());

        Map<Long, Opcion> existentes = g.getOpciones().stream().collect(Collectors.toMap(Opcion::getId, Function.identity()));
        List<Opcion> nuevas = new ArrayList<>();
        for (int i = 0; i < dto.opciones().size(); i++) {
            OpcionDto o = dto.opciones().get(i);
            Opcion opcion = o.id() == null ? new Opcion(g) : Optional.ofNullable(existentes.get(o.id()))
                    .orElseThrow(() -> new EntityNotFoundException("Opción no encontrada: " + o.id()));
            opcion.cambiar(o.nombre().trim(), o.suplemento(), o.disponible(), i);
            nuevas.add(opcion);
        }
        g.getOpciones().clear();
        g.getOpciones().addAll(nuevas);
        GrupoOpcionesDto guardado = dto(grupos.saveAndFlush(g));
        eventos.publishEvent(CartaComunService.Cambio.aqui());
        return guardado;
    }

    /** Un grupo de la carta de otro local: aquí se dice si hoy queda y, si no sigue los precios, lo que suma. */
    private GrupoOpcionesDto guardarComun(GrupoOpciones g, GrupoOpcionesDto dto) {
        boolean precios = !cartaComun.preciosDelModelo();
        Map<Long, OpcionDto> pedidas = dto.opciones().stream().filter(o -> o.id() != null).collect(Collectors.toMap(OpcionDto::id, Function.identity(), (a, b) -> a));
        for (Opcion o : g.getOpciones()) {
            OpcionDto p = pedidas.get(o.getId());
            if (p != null) o.cambiar(o.getNombre(), precios ? p.suplemento() : o.getSuplemento(), p.disponible(), o.getOrden());
        }
        return dto(grupos.saveAndFlush(g));
    }

    private GrupoOpciones grupo(Long id) {
        return grupos.findById(id).orElseThrow(() -> new EntityNotFoundException("Grupo no encontrado: " + id));
    }

    private static GrupoOpcionesDto dto(GrupoOpciones g) {
        return new GrupoOpcionesDto(g.getId(), g.getNombre(), g.getMinimo(), g.getMaximo(), g.isParaTodos(), g.getOrden(),
                g.getOpciones().stream().map(o -> new OpcionDto(o.getId(), o.getNombre(), o.getSuplemento(), o.isDisponible())).toList(),
                g.getOrigenId() != null);
    }
}
