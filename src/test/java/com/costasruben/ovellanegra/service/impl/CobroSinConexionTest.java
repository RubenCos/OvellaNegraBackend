package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.PagarTicketRequest;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.security.Sesion;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Qué hora real se guarda en un cobro hecho sin conexión. */
class CobroSinConexionTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 21, 22, 0);
    private static final Sesion CAMARERO_EN_TPV1 =
            new Sesion("x", 1L, TipoToken.EMPLEADO, 5L, "TPV1", 2L, "Ana", RolEmpleado.CAMARERO);

    private static PagarTicketRequest pagoA(LocalDateTime hora) {
        PagarTicketRequest r = new PagarTicketRequest();
        r.setFechaHoraCliente(hora);
        return r;
    }

    @Test
    void desdeUnDispositivo_seGuardaLaHoraDelTpv() {
        LocalDateTime antes = AHORA.minusMinutes(40);
        assertThat(CobroServiceImpl.fechaCobroSinConexion(pagoA(antes), CAMARERO_EN_TPV1, AHORA)).isEqualTo(antes);
    }

    @Test
    void sinHoraDelTpv_esUnCobroEnLinea() {
        assertThat(CobroServiceImpl.fechaCobroSinConexion(pagoA(null), CAMARERO_EN_TPV1, AHORA)).isNull();
    }

    @Test
    void unaHoraFutura_seIgnora() {
        assertThat(CobroServiceImpl.fechaCobroSinConexion(pagoA(AHORA.plusMinutes(5)), CAMARERO_EN_TPV1, AHORA)).isNull();
    }

    @Test
    void sinSesionOSinDispositivo_seIgnora() {
        Sesion admin = new Sesion("admin", 1L, TipoToken.ADMIN, null, null, null, null, null);
        assertThat(CobroServiceImpl.fechaCobroSinConexion(pagoA(AHORA.minusHours(1)), null, AHORA)).isNull();
        assertThat(CobroServiceImpl.fechaCobroSinConexion(pagoA(AHORA.minusHours(1)), admin, AHORA)).isNull();
    }
}
