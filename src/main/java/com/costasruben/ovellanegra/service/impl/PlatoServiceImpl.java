package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.LineaComandaRepository;
import com.costasruben.ovellanegra.repository.MenuPlatoRepository;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import com.costasruben.ovellanegra.service.OpcionesService;
import com.costasruben.ovellanegra.service.PlatoService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PlatoServiceImpl implements PlatoService {

    private final PlatoRepository platoRepository;
    private final TiempoRealPublisher tiempoReal;
    private final OpcionesService opciones;
    private final MenuPlatoRepository menuPlatos;
    private final LineaComandaRepository lineas;

    @Override
    public List<PlatoDto> obtenerCarta() {
        return platoRepository.findByDisponibleTrueConAlergenos().stream().map(this::toDto).toList();
    }

    @Override
    public List<PlatoDto> obtenerTodos() {
        return platoRepository.findAllConAlergenos().stream().map(this::toDto).toList();
    }

    @Override
    public List<PlatoDto> obtenerPorCategoria(CategoriaPlato categoria) {
        return platoRepository.findByCategoriaAndDisponibleTrueConAlergenos(categoria).stream().map(this::toDto).toList();
    }

    @Override
    public PlatoDto obtenerPorId(Long id) {
        return toDto(findById(id));
    }

    @Override
    @Transactional
    public PlatoDto crear(PlatoDto dto) {
        noEsMenu(dto.getCategoria());
        Plato plato = Plato.builder()
                .nombre(dto.getNombre())
                .descripcion(dto.getDescripcion())
                .precio(dto.getPrecio())
                .categoria(dto.getCategoria())
                .disponible(dto.getDisponible() != null ? dto.getDisponible() : true)
                .imagenUrl(dto.getImagenUrl())
                .subcategoria(dto.getSubcategoria())
                .accesoDirecto(Boolean.TRUE.equals(dto.getAccesoDirecto()))
                .sugerencia(Boolean.TRUE.equals(dto.getSugerencia()))
                // Si el frontend envía responsable explícito, se usa; si no, @PrePersist lo deriva
                .responsable(dto.getResponsable() != null
                        ? dto.getResponsable()
                        : (dto.getCategoria() == CategoriaPlato.BEBIDA ? Responsable.BARRA : Responsable.COCINA))
                .alergenos(dto.getAlergenos() != null ? dto.getAlergenos() : Set.of())
                .grupoIds(grupos(dto))
                .permiteMediaRacion(dto.getPermiteMediaRacion() != null ? dto.getPermiteMediaRacion() : false)
                .precioMediaRacion(dto.getPrecioMediaRacion())
                .build();
        return toDto(platoRepository.save(plato));
    }

    @Override
    @Transactional
    public PlatoDto actualizar(Long id, PlatoDto dto) {
        Plato plato = findById(id);
        if (plato.getCategoria() != CategoriaPlato.MENU) noEsMenu(dto.getCategoria());
        plato.setNombre(dto.getNombre());
        plato.setDescripcion(dto.getDescripcion());
        plato.setPrecio(dto.getPrecio());
        plato.setCategoria(dto.getCategoria());
        plato.setImagenUrl(dto.getImagenUrl());
        plato.setSubcategoria(dto.getSubcategoria());
        if (dto.getAccesoDirecto() != null) plato.setAccesoDirecto(dto.getAccesoDirecto());
        if (dto.getSugerencia() != null) plato.setSugerencia(dto.getSugerencia());
        if (dto.getResponsable() != null) {
            plato.setResponsable(dto.getResponsable());
        }
        if (dto.getAlergenos() != null) {
            plato.setAlergenos(dto.getAlergenos());
        }
        if (dto.getGrupoIds() != null) plato.setGrupoIds(grupos(dto));
        plato.setPermiteMediaRacion(dto.getPermiteMediaRacion() != null ? dto.getPermiteMediaRacion() : false);
        plato.setPrecioMediaRacion(dto.getPrecioMediaRacion());
        return toDto(platoRepository.save(plato));
    }

    @Override
    @Transactional
    public void cambiarDisponibilidad(Long id, boolean disponible) {
        Plato plato = findById(id);
        plato.setDisponible(disponible);
        platoRepository.save(plato);
        tiempoReal.plato(plato);
    }

    /**
     * Fija las raciones disponibles hoy (lo hace el encargado a mano, sin
     * reinicio automático). Un valor > 0 reactiva el plato en la carta; 0 lo
     * oculta. Null borra el límite y devuelve el control a `disponible` manual.
     */
    @Override
    @Transactional
    public void actualizarRaciones(Long id, BigDecimal raciones) {
        Plato plato = findById(id);
        plato.setRacionesDisponibles(raciones);
        if (raciones != null) {
            plato.setDisponible(raciones.compareTo(BigDecimal.ZERO) > 0);
        }
        platoRepository.save(plato);
        tiempoReal.plato(plato);
    }

    @Override
    @Transactional
    public void eliminar(Long id) {
        Plato plato = findById(id);
        if (lineas.existsByPlatoId(id))
            throw new RestauranteException("'" + plato.getNombre() + "' ya se ha vendido y sale en tickets: márcalo como no disponible en vez de borrarlo.");
        menuPlatos.findFirstByPlatoId(id).ifPresent(mp -> {
            throw new RestauranteException("'" + plato.getNombre() + "' está en el menú «" + mp.getMenu().getNombre() + "»: quítalo antes.");
        });
        menuPlatos.deleteByMenuId(id);
        platoRepository.delete(plato);
    }

    private static void noEsMenu(CategoriaPlato categoria) {
        if (categoria == CategoriaPlato.MENU)
            throw new RestauranteException("Los menús del día se crean y se cambian en su propia pantalla.");
    }

    private Set<Long> grupos(PlatoDto dto) {
        if (dto.getGrupoIds() == null || dto.getGrupoIds().isEmpty()) return new HashSet<>();
        opciones.exigirQueExistan(dto.getGrupoIds());
        return new HashSet<>(dto.getGrupoIds());
    }

    // ── helpers ───────────────────────────────────────────────

    private Plato findById(Long id) {
        return platoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Plato no encontrado: " + id));
    }

    public PlatoDto toDto(Plato p) {
        PlatoDto dto = new PlatoDto();
        dto.setId(p.getId());
        dto.setNombre(p.getNombre());
        dto.setDescripcion(p.getDescripcion());
        dto.setPrecio(p.getPrecio());
        dto.setCategoria(p.getCategoria());
        dto.setDisponible(p.getDisponible());
        dto.setImagenUrl(p.getImagenUrl());
        dto.setSubcategoria(p.getSubcategoria());
        dto.setSugerencia(p.getSugerencia());
        dto.setAccesoDirecto(p.getAccesoDirecto());
        dto.setResponsable(p.getResponsable());
        dto.setAlergenos(p.getAlergenos());
        dto.setGrupoIds(Set.copyOf(p.getGrupoIds()));
        dto.setRacionesDisponibles(p.getRacionesDisponibles());
        dto.setPermiteMediaRacion(p.getPermiteMediaRacion());
        dto.setPrecioMediaRacion(p.getPrecioMediaRacion());
        return dto;
    }
}