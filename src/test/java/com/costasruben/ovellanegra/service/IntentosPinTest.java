package com.costasruben.ovellanegra.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IntentosPinTest {

    private Instant ahora = Instant.parse("2026-12-22T20:00:00Z");
    private final IntentosPin intentos = new IntentosPin(new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return ahora; }
    });

    private boolean falla(long rid) { return intentos.comprobar(rid, () -> false); }

    private void bloqueadoCon(String mensaje, Runnable accion) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode().value()).isEqualTo(423);
            assertThat(e.getReason()).isEqualTo("Demasiados intentos. Prueba en " + mensaje);
        });
    }

    @Test
    void elQuintoFalloBloquea_yLaEsperaSeDoblaHastaUnaHora() {
        for (int i = 0; i < 4; i++) assertThat(falla(1)).isFalse();
        int[] minutos = {1, 2, 4, 8, 16, 32, 60, 60};
        for (int m : minutos) {
            bloqueadoCon(m == 1 ? "60 s." : m + " min.", () -> falla(1));
            ahora = ahora.plus(Duration.ofMinutes(m)).minusSeconds(1);
            // Mientras dura ni se mira el PIN, y probar no alarga la espera.
            bloqueadoCon("1 s.", () -> intentos.comprobar(1L, () -> { throw new AssertionError("no debe mirarlo"); }));
            ahora = ahora.plusSeconds(1);
        }
    }

    @Test
    void acertar_olvidar_oUnDiaSinFallos_empiezanDeCero() {
        for (int i = 0; i < 4; i++) falla(1);
        assertThat(intentos.comprobar(1L, () -> true)).isTrue();
        for (int i = 0; i < 4; i++) assertThat(falla(1)).isFalse();
        bloqueadoCon("60 s.", () -> falla(1));
        intentos.olvidar(1L);
        for (int i = 0; i < 4; i++) assertThat(falla(1)).isFalse();
        ahora = ahora.plus(Duration.ofHours(25));
        assertThat(falla(1)).isFalse();
    }

    @Test
    void cadaRestauranteLlevaSuCuenta() {
        for (int i = 0; i < 4; i++) falla(1);
        bloqueadoCon("60 s.", () -> falla(1));
        assertThat(falla(2)).isFalse();
        assertThat(intentos.comprobar(2L, () -> true)).isTrue();
    }

    @Test
    void muchosIntentosALaVez_soloMiranElPinLosPermitidos() throws Exception {
        AtomicInteger mirados = new AtomicInteger();
        try (var hilos = Executors.newFixedThreadPool(30)) {
            CountDownLatch salida = new CountDownLatch(1);
            for (int i = 0; i < 30; i++) hilos.submit(() -> {
                salida.await();
                return intentos.comprobar(1L, () -> { mirados.incrementAndGet(); return false; });
            });
            salida.countDown();
            hilos.shutdown();
            assertThat(hilos.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(mirados.get()).isEqualTo(5);
    }
}
