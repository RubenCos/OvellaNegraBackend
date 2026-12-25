package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.PlatoDto;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatoServiceImplTest {

    @Mock private PlatoRepository platoRepository;
    @Mock private TiempoRealPublisher tiempoReal;
    @Mock private org.springframework.context.ApplicationEventPublisher eventos;

    @InjectMocks
    private PlatoServiceImpl platoService;

    @org.junit.jupiter.api.BeforeEach
    void enUnRestaurante() {
        com.costasruben.ovellanegra.tenant.TenantContext.set(1L);
    }

    @org.junit.jupiter.api.AfterEach
    void fuera() {
        com.costasruben.ovellanegra.tenant.TenantContext.clear();
    }

    private Plato plato() {
        return Plato.builder().id(3L).nombre("Croquetas").precio(new BigDecimal("8.50"))
                .categoria(CategoriaPlato.ENTRANTE).disponible(true).build();
    }

    @Test
    void actualizarRaciones_conValorPositivo_activaElPlato() {
        Plato plato = plato();
        plato.setDisponible(false);
        when(platoRepository.findById(3L)).thenReturn(Optional.of(plato));
        when(platoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        platoService.actualizarRaciones(3L, new BigDecimal("15.0"));

        assertThat(plato.getRacionesDisponibles()).isEqualByComparingTo("15.0");
        assertThat(plato.getDisponible()).isTrue();
    }

    @Test
    void actualizarRaciones_conCero_ocultaElPlato() {
        Plato plato = plato();
        when(platoRepository.findById(3L)).thenReturn(Optional.of(plato));
        when(platoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        platoService.actualizarRaciones(3L, BigDecimal.ZERO);
        verify(tiempoReal).plato(plato);

        assertThat(plato.getDisponible()).isFalse();
    }

    @Test
    void actualizarRaciones_conNull_borraElLimiteSinTocarDisponible() {
        Plato plato = plato();
        plato.setRacionesDisponibles(new BigDecimal("5.0"));
        plato.setDisponible(false);
        when(platoRepository.findById(3L)).thenReturn(Optional.of(plato));
        when(platoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        platoService.actualizarRaciones(3L, null);

        assertThat(plato.getRacionesDisponibles()).isNull();
        assertThat(plato.getDisponible()).isFalse();
    }

    @Test
    void crear_mapeaPermiteMediaRacionYPrecioMedia() {
        when(platoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        PlatoDto dto = new PlatoDto();
        dto.setNombre("Croquetas");
        dto.setPrecio(new BigDecimal("8.50"));
        dto.setCategoria(CategoriaPlato.ENTRANTE);
        dto.setPermiteMediaRacion(true);
        dto.setPrecioMediaRacion(new BigDecimal("4.50"));

        PlatoDto creado = platoService.crear(dto);

        assertThat(creado.getPermiteMediaRacion()).isTrue();
        assertThat(creado.getPrecioMediaRacion()).isEqualByComparingTo("4.50");
    }

    @Test
    void actualizar_laSugerenciaDelDiaNoCambiaLaCategoria_ySinDecirNadaSeConserva() {
        Plato plato = plato();
        when(platoRepository.findById(3L)).thenReturn(Optional.of(plato));
        when(platoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        PlatoDto dto = new PlatoDto();
        dto.setNombre("Croquetas");
        dto.setPrecio(new BigDecimal("8.50"));
        dto.setCategoria(CategoriaPlato.ENTRANTE);
        dto.setSugerencia(true);

        assertThat(platoService.actualizar(3L, dto).getSugerencia()).isTrue();
        assertThat(plato.getCategoria()).isEqualTo(CategoriaPlato.ENTRANTE);
        dto.setSugerencia(null); // un TPV o un backoffice de antes no conoce el campo
        assertThat(platoService.actualizar(3L, dto).getSugerencia()).isTrue();
        dto.setSugerencia(false);
        assertThat(platoService.actualizar(3L, dto).getSugerencia()).isFalse();
    }

    @Test
    void obtenerTodos_incluyePlatosNoDisponibles() {
        Plato disponible = plato();
        Plato agotado = plato();
        agotado.setId(4L);
        agotado.setDisponible(false);
        when(platoRepository.findAllConAlergenos()).thenReturn(List.of(disponible, agotado));

        List<PlatoDto> todos = platoService.obtenerTodos();

        assertThat(todos).hasSize(2);
        assertThat(todos).anyMatch(p -> !p.getDisponible());
    }
}
