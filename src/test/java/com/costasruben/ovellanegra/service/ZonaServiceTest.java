package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MesaPlanoRequest;
import com.costasruben.ovellanegra.dto.ZonaDto;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Zona;
import com.costasruben.ovellanegra.enums.FormaMesa;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.ComandaRepository;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.repository.ZonaRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ZonaServiceTest {

    @Mock private ZonaRepository zonaRepository;
    @Mock private MesaRepository mesaRepository;
    @Mock private ComandaRepository comandaRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private TenantRunner tenantRunner;

    private ZonaService servicio;
    private Zona salon;

    @BeforeEach
    void setUp() {
        servicio = new ZonaService(zonaRepository, mesaRepository, comandaRepository, ticketRepository, tenantRunner);
        salon = new Zona("Salón", 0);
        ReflectionTestUtils.setField(salon, "id", 1L);
        when(zonaRepository.findById(1L)).thenReturn(Optional.of(salon));
    }

    private Mesa mesa(long id, int numero, Zona zona) {
        return Mesa.builder().id(id).numero(numero).capacidad(4).zona(zona).build();
    }

    private MesaPlanoRequest plano(Long id, int numero) {
        return new MesaPlanoRequest(id, numero, 4, FormaMesa.REDONDA, false, 10.0, 20.0);
    }

    @Test
    void guardarPlano_creaActualizaYQuitaMesas() {
        Mesa m1 = mesa(11L, 1, salon), m2 = mesa(12L, 2, salon);
        when(mesaRepository.findAll()).thenReturn(List.of(m1, m2));
        when(mesaRepository.findByZonaIdOrderByNumeroAsc(1L)).thenReturn(List.of(m1, m2));
        when(mesaRepository.findAllById(any())).thenReturn(List.of(m1));
        List<Mesa> guardadas = new ArrayList<>();
        when(mesaRepository.save(any())).thenAnswer(inv -> { guardadas.add(inv.getArgument(0)); return inv.getArgument(0); });

        ZonaDto r = servicio.guardarPlano(1L, List.of(plano(11L, 1), plano(null, 3)));

        assertThat(r.nombre()).isEqualTo("Salón");
        verify(mesaRepository).deleteAll(List.of(m2));
        assertThat(guardadas).extracting(Mesa::getNumero).containsExactly(1, 3);
        assertThat(guardadas).allSatisfy(m -> {
            assertThat(m.getZona()).isSameAs(salon);
            assertThat(m.getForma()).isEqualTo(FormaMesa.REDONDA);
        });
    }

    @Test
    void guardarPlano_numeroRepetidoEnElPlano_falla() {
        assertThatThrownBy(() -> servicio.guardarPlano(1L, List.of(plano(null, 4), plano(null, 4))))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("repetida");
        verify(mesaRepository, never()).save(any());
    }

    @Test
    void guardarPlano_numeroUsadoEnOtraZona_falla() {
        Zona terraza = new Zona("Terraza", 1);
        ReflectionTestUtils.setField(terraza, "id", 2L);
        when(mesaRepository.findAll()).thenReturn(List.of(mesa(20L, 7, terraza)));

        assertThatThrownBy(() -> servicio.guardarPlano(1L, List.of(plano(null, 7))))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("otra zona");
        verify(mesaRepository, never()).save(any());
    }

    @Test
    void guardarPlano_quitarUnaMesaConHistorial_devuelve409() {
        Mesa conPedidos = mesa(11L, 1, salon);
        when(mesaRepository.findAll()).thenReturn(List.of(conPedidos));
        when(mesaRepository.findByZonaIdOrderByNumeroAsc(1L)).thenReturn(List.of(conPedidos));
        when(comandaRepository.existsByMesaId(11L)).thenReturn(true);

        assertThatThrownBy(() -> servicio.guardarPlano(1L, List.of()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(mesaRepository, never()).deleteAll(any());
    }

    @Test
    void guardarPlano_intercambiarNumeros_aparcaAntesDeVolcar() {
        Mesa m1 = mesa(11L, 1, salon), m2 = mesa(12L, 2, salon);
        when(mesaRepository.findAll()).thenReturn(List.of(m1, m2));
        when(mesaRepository.findByZonaIdOrderByNumeroAsc(1L)).thenReturn(List.of(m1, m2));
        when(mesaRepository.findAllById(any())).thenReturn(List.of(m1, m2));

        servicio.guardarPlano(1L, List.of(plano(11L, 2), plano(12L, 1)));

        // Un flush con los números aparcados y otro con los definitivos.
        verify(mesaRepository, times(2)).flush();
        assertThat(m1.getNumero()).isEqualTo(2);
        assertThat(m2.getNumero()).isEqualTo(1);
    }

    @Test
    void borrar_zonaConMesas_devuelve409() {
        when(mesaRepository.existsByZonaId(1L)).thenReturn(true);
        assertThatThrownBy(() -> servicio.borrar(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(zonaRepository, never()).delete(any());
    }
}
