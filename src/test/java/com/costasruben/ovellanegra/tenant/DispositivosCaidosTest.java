package com.costasruben.ovellanegra.tenant;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;

import static org.assertj.core.api.Assertions.assertThat;

class DispositivosCaidosTest {

    private final DispositivosCaidos caidos = new DispositivosCaidos();

    @Test
    void quienSeDespide_noEstaCaido_yQuienSeCorta_siHastaQueVuelve() {
        caidos.conecta(1L, "a");
        caidos.conecta(2L, "b");
        caidos.cierra(1L, "a", true);
        caidos.cierra(2L, "b", false);
        assertThat(caidos.desde()).containsOnlyKeys(2L);
        caidos.conecta(2L, "c");
        assertThat(caidos.desde()).isEmpty();
    }

    @Test
    void vuelveEnLaPantallaDelPin_oCierraLaAplicacion_noAvisa() {
        caidos.conecta(1L, "a");
        caidos.cierra(1L, "a", false);
        caidos.vuelve(1L);
        assertThat(caidos.desde()).isEmpty();
        assertThat(DispositivosCaidos.seDespide(CloseStatus.GOING_AWAY)).isTrue();
        assertThat(DispositivosCaidos.seDespide(CloseStatus.NO_CLOSE_FRAME)).isFalse();
        assertThat(DispositivosCaidos.seDespide(CloseStatus.PROTOCOL_ERROR)).isFalse();
    }

    /** Tras un corte, el TPV reconecta antes de que el servidor dé por muerta la conexión vieja. */
    @Test
    void siYaHaReconectado_queCaduqueLaViejaNoLoDaPorCaido() {
        caidos.conecta(1L, "vieja");
        caidos.conecta(1L, "nueva");
        caidos.cierra(1L, "vieja", false);
        assertThat(caidos.desde()).isEmpty();
        caidos.cierra(1L, "nueva", false);
        assertThat(caidos.desde()).containsOnlyKeys(1L);
    }
}
