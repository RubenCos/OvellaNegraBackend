package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.AccesoSoporteRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SoporteServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-22T10:00:00Z");

    private final RestauranteRepository restaurantes = mock(RestauranteRepository.class);
    private final AccesoSoporteRepository accesos = mock(AccesoSoporteRepository.class);
    private final JwtService jwt = mock(JwtService.class);
    private final TenantRunner tenantRunner = mock(TenantRunner.class);
    private final SoporteService servicio = new SoporteService(restaurantes, accesos, jwt, tenantRunner);
    private final Restaurante casa = new Restaurante("Casa", "casa", "CASA", "h", false);

    @BeforeEach
    void preparar() {
        ReflectionTestUtils.setField(casa, "id", 1L);
        when(restaurantes.findById(1L)).thenReturn(Optional.of(casa));
        when(tenantRunner.enTenant(eq(1L), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        when(jwt.generarTokenSoporte("CASA", 1L)).thenReturn("jwt");
        a(AHORA);
    }

    private void a(Instant cuando) { servicio.reloj = Clock.fixed(cuando, ZoneOffset.UTC); }

    private void rechaza(String codigo) {
        assertThatThrownBy(() -> servicio.canjear(codigo))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unCodigoEntraUnaSolaVezYQuedaApuntadoQuien() {
        String codigo = servicio.crearCodigo(1L, "operador").codigo();
        assertThat(servicio.canjear(codigo).token()).isEqualTo("jwt");
        verify(accesos).save(argThat(x -> x.getUsuario().equals("operador") && x.getFecha() != null));
        rechaza(codigo);
        verify(accesos, times(1)).save(any());
    }

    @Test
    void valeHastaLos60Segundos_yNiUnoMas() {
        String justo = servicio.crearCodigo(1L, "operador").codigo(), tarde = servicio.crearCodigo(1L, "operador").codigo();
        a(AHORA.plus(SoporteService.VIDA_CODIGO));
        assertThat(servicio.canjear(justo).token()).isEqualTo("jwt");
        a(AHORA.plus(SoporteService.VIDA_CODIGO).plus(Duration.ofMillis(1)));
        rechaza(tarde);
    }

    @Test
    void unCodigoInventadoNoEntraNiSeApunta() {
        rechaza("inventado");
        verifyNoInteractions(accesos, jwt);
    }

    @Test
    void suspendido_noDaCodigo_yElQueYaSeDioDejaDeValer() {
        String codigo = servicio.crearCodigo(1L, "operador").codigo();
        casa.suspender("Impago");
        rechaza(codigo);
        assertThatThrownBy(() -> servicio.crearCodigo(1L, "operador")).isInstanceOf(RestauranteException.class);
        verifyNoInteractions(accesos, jwt);
    }

    @Test
    void siNoSePuedeApuntar_noSeEntra() {
        when(accesos.save(any())).thenThrow(new IllegalStateException("sin base de datos"));
        String codigo = servicio.crearCodigo(1L, "operador").codigo();
        assertThatThrownBy(() -> servicio.canjear(codigo)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(jwt);
    }
}
