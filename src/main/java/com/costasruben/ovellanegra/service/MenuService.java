package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MenuDto;
import com.costasruben.ovellanegra.dto.MenuPlatoDto;
import com.costasruben.ovellanegra.entities.MenuPlato;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.ParteMenu;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.MenuPlatoRepository;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Menús del día. Un menú es un plato de la categoría MENU, para que el cobro, los descuentos y las facturas lo
 * traten como a cualquier otro, más la lista de platos entre los que se elige.
 */
@Service
public class MenuService {

    private final PlatoRepository platos;
    private final MenuPlatoRepository menuPlatos;
    private final TiempoRealPublisher tiempoReal;

    public MenuService(PlatoRepository platos, MenuPlatoRepository menuPlatos, TiempoRealPublisher tiempoReal) {
        this.platos = platos;
        this.menuPlatos = menuPlatos;
        this.tiempoReal = tiempoReal;
    }

    @Transactional(readOnly = true)
    public List<MenuDto> listar() {
        Map<Long, List<MenuPlato>> porMenu = menuPlatos.todos().stream()
                .collect(Collectors.groupingBy(mp -> mp.getMenu().getId(), LinkedHashMap::new, Collectors.toList()));
        return platos.findByCategoria(CategoriaPlato.MENU).stream()
                .map(m -> dto(m, porMenu.getOrDefault(m.getId(), List.of()))).toList();
    }

    /** Lo que ve el cliente en la carta: solo los menús de hoy y lo que queda de cada uno. */
    @Transactional(readOnly = true)
    public List<MenuDto> disponibles() {
        return listar().stream().filter(MenuDto::disponible)
                .map(m -> new MenuDto(m.id(), m.nombre(), m.descripcion(), m.precio(), true,
                        m.platos().stream().filter(p -> Boolean.TRUE.equals(p.disponible())).toList(), m.dias()))
                .toList();
    }

    @Transactional
    public MenuDto crear(MenuDto dto) {
        return guardar(Plato.builder().categoria(CategoriaPlato.MENU).build(), dto);
    }

    @Transactional
    public MenuDto modificar(Long id, MenuDto dto) {
        return guardar(menu(id), dto);
    }

    private MenuDto guardar(Plato menu, MenuDto dto) {
        Set<String> vistos = new HashSet<>();
        for (MenuPlatoDto p : dto.platos())
            if (!vistos.add(p.parte() + "-" + p.platoId())) throw new RestauranteException("Hay un plato repetido en la misma parte del menú.");
        menu.setNombre(dto.nombre().trim());
        menu.setDescripcion(dto.descripcion() == null || dto.descripcion().isBlank() ? null : dto.descripcion().trim());
        menu.setPrecio(dto.precio());
        boolean otrosDias = dto.dias() != null && !dto.dias().equals(menu.getDiasMenu());
        if (otrosDias) menu.setDiasMenu(new HashSet<>(dto.dias()));
        // Al cambiar los días se mira si hoy toca; si no, se respeta lo que se haya decidido para hoy.
        menu.setDisponible(otrosDias && !dto.dias().isEmpty() ? JornadaService.saleHoy(menu) : dto.disponible());
        Plato guardado = platos.save(menu);

        menuPlatos.deleteByMenuId(guardado.getId());
        List<MenuPlato> elegibles = new ArrayList<>();
        for (MenuPlatoDto p : dto.platos()) {
            Plato plato = platos.findById(p.platoId())
                    .orElseThrow(() -> new EntityNotFoundException("Plato no encontrado: " + p.platoId()));
            if (plato.getCategoria() == CategoriaPlato.MENU) throw new RestauranteException("Un menú no puede ir dentro de otro.");
            elegibles.add(menuPlatos.save(new MenuPlato(guardado, plato, p.parte(), p.suplemento())));
        }
        tiempoReal.carta();
        return dto(guardado, elegibles);
    }

    /** Los platos del menú por parte y plato, para comprobar lo que se pide. */
    @Transactional(readOnly = true)
    public Map<ParteMenu, Map<Long, MenuPlato>> eleccionesDe(Long menuId) {
        return menuPlatos.delMenu(menuId).stream().collect(Collectors.groupingBy(MenuPlato::getParte,
                Collectors.toMap(mp -> mp.getPlato().getId(), mp -> mp)));
    }

    private Plato menu(Long id) {
        return platos.findById(id).filter(p -> p.getCategoria() == CategoriaPlato.MENU)
                .orElseThrow(() -> new EntityNotFoundException("Menú no encontrado: " + id));
    }

    private static MenuDto dto(Plato m, List<MenuPlato> elegibles) {
        return new MenuDto(m.getId(), m.getNombre(), m.getDescripcion(), m.getPrecio(), Boolean.TRUE.equals(m.getDisponible()),
                elegibles.stream().map(mp -> new MenuPlatoDto(mp.getPlato().getId(), mp.getPlato().getNombre(), mp.getParte(),
                        mp.getSuplemento(), mp.getPlato().getDisponible())).toList(), Set.copyOf(m.getDiasMenu()));
    }
}
