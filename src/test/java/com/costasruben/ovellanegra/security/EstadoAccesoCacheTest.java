package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.DispositivoRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EstadoAccesoCacheTest {

    private final RestauranteRepository restaurantes = mock(RestauranteRepository.class);
    private final DispositivoRepository dispositivos = mock(DispositivoRepository.class);
    private final com.costasruben.ovellanegra.repository.PropietarioRepository propietarios = mock(com.costasruben.ovellanegra.repository.PropietarioRepository.class);
    private final TenantRunner tenantRunner = mock(TenantRunner.class);
    private final AtomicLong ahora = new AtomicLong(1_000);
    private final EstadoAccesoCache cache = new EstadoAccesoCache(restaurantes, dispositivos, propietarios, tenantRunner, ahora::get);

    private final Restaurante r = new Restaurante("A", "a", "A", "h", false);

    @Test
    void dentroDelTtl_noVuelveAConsultar() {
        when(restaurantes.findById(1L)).thenReturn(Optional.of(r));
        assertThat(cache.restauranteActivo(1L)).isTrue();
        r.suspender("x");
        ahora.addAndGet(EstadoAccesoCache.TTL.toMillis() - 1);
        assertThat(cache.restauranteActivo(1L)).isTrue();
        verify(restaurantes, times(1)).findById(1L);
    }

    @Test
    void pasadoElTtl_refresca() {
        when(restaurantes.findById(1L)).thenReturn(Optional.of(r));
        cache.restauranteActivo(1L);
        r.suspender("x");
        ahora.addAndGet(EstadoAccesoCache.TTL.toMillis());
        assertThat(cache.restauranteActivo(1L)).isFalse();
    }

    @Test
    void invalidar_aplicaElCambioAlMomento() {
        when(restaurantes.findById(1L)).thenReturn(Optional.of(r));
        cache.restauranteActivo(1L);
        r.suspender("x");
        cache.invalidarRestaurante(1L);
        assertThat(cache.restauranteActivo(1L)).isFalse();
    }

    @Test
    void restauranteInexistente_cuentaComoInactivo() {
        when(restaurantes.findById(9L)).thenReturn(Optional.empty());
        assertThat(cache.restauranteActivo(9L)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void dispositivo_seLeeEnSuTenantYSeInvalida() {
        Dispositivo d = mock(Dispositivo.class);
        when(d.isActivo()).thenReturn(true, false);
        when(dispositivos.findById(5L)).thenReturn(Optional.of(d));
        when(tenantRunner.enTenant(eq(1L), any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());

        assertThat(cache.dispositivoActivo(1L, 5L)).isTrue();
        assertThat(cache.dispositivoActivo(1L, 5L)).isTrue();
        cache.invalidarDispositivo(5L);
        assertThat(cache.dispositivoActivo(1L, 5L)).isFalse();
        verify(tenantRunner, times(2)).enTenant(eq(1L), any(Supplier.class));
    }
}
