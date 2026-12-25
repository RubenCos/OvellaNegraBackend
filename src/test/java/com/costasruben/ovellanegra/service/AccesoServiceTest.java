package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.entities.Empleado;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoDispositivo;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.repository.DispositivoRepository;
import com.costasruben.ovellanegra.repository.EmpleadoRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.SerieTicketRepository;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccesoServiceTest {

    @Mock private RestauranteRepository restauranteRepository;
    @Mock private DispositivoRepository dispositivoRepository;
    @Mock private EmpleadoRepository empleadoRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtService jwtService;
    @Mock private TenantRunner tenantRunner;
    @Mock private EstadoAccesoCache estadoAcceso;
    @Mock private SerieTicketRepository serieTicketRepository;
    @Mock private RedService red;

    @Mock private com.costasruben.ovellanegra.repository.PropietarioRepository propietarios;
    private AccesoService servicio;
    private final Sesion tpv = new Sesion("TPV1", 1L, TipoToken.DISPOSITIVO, 5L, "TPV1", null, null, null);

    @BeforeEach
    void setUp() {
        servicio = new AccesoService(restauranteRepository, dispositivoRepository, empleadoRepository,
                passwordEncoder, jwtService, tenantRunner, estadoAcceso, serieTicketRepository, new IntentosPin(), red, propietarios);
    }

    private Restaurante ovella() {
        Restaurante r = new Restaurante("Ovella Negra", "ovella-negra", "OVELLA", "hash-r", false);
        ReflectionTestUtils.setField(r, "id", 1L);
        return r;
    }

    private Empleado ana() {
        Empleado e = new Empleado("Ana", RolEmpleado.CAMARERO, "hash-e", "#7FD1AE");
        ReflectionTestUtils.setField(e, "id", 2L);
        return e;
    }

    private void dispositivoActivo(boolean activo) {
        Dispositivo d = new Dispositivo("Barra", TipoDispositivo.TPV, "TPV1");
        d.setActivo(activo);
        when(dispositivoRepository.findById(5L)).thenReturn(Optional.of(d));
    }

    // ── Registro de dispositivos ────────────────────────────────

    @Test
    @SuppressWarnings("unchecked")
    void registrarDispositivo_conCredencialesBuenas_leDaLaSiguienteSerieLibre() {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("ovella")).thenReturn(Optional.of(ovella()));
        when(passwordEncoder.matches("1234", "hash-r")).thenReturn(true);
        when(tenantRunner.enTenant(eq(1L), any())).thenAnswer(inv -> ((Supplier<Object>) inv.getArgument(1)).get());
        when(dispositivoRepository.existsBySerie("TPV1")).thenReturn(true);
        when(dispositivoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.generarTokenDispositivo(eq(1L), any(), eq("TPV2"), eq(TipoDispositivo.TPV))).thenReturn("tok");

        DispositivoRegistradoDto r = servicio.registrarDispositivo(
                new RegistrarDispositivoRequest("ovella", "1234", "Barra", TipoDispositivo.TPV, null));

        assertThat(r.token()).isEqualTo("tok");
        assertThat(r.dispositivo().serie()).isEqualTo("TPV2");
        assertThat(r.slug()).isEqualTo("ovella-negra");
    }

    @Test
    void registrarDispositivo_conPinMalo_devuelve401YNoCreaNada() {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("ovella")).thenReturn(Optional.of(ovella()));
        when(passwordEncoder.matches("0000", "hash-r")).thenReturn(false);

        assertThatThrownBy(() -> servicio.registrarDispositivo(
                new RegistrarDispositivoRequest("ovella", "0000", "Barra", TipoDispositivo.TPV, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verifyNoInteractions(tenantRunner, dispositivoRepository);
    }

    @Test
    void entrarRegistrarYCambiarElPin_comparten_elLimiteDeIntentos() {
        when(restauranteRepository.findByCodigoIgnoreCaseAndActivoTrue("ovella")).thenReturn(Optional.of(ovella()));
        for (int i = 0; i < 4; i++) assertThat(servicio.identificar("ovella", "0000")).isEmpty();

        // El quinto fallo, por la otra puerta, bloquea las dos; ni el PIN bueno entra hasta que pase la espera.
        for (String pin : new String[]{"0000", "1234"})
            assertThatThrownBy(() -> servicio.registrarDispositivo(new RegistrarDispositivoRequest("ovella", pin, "Barra", TipoDispositivo.TPV, null)))
                    .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.LOCKED));
        verify(passwordEncoder, never()).matches("1234", "hash-r");
        verifyNoInteractions(tenantRunner);
    }

    @Test
    void identificar_unCodigoQueNoExiste_noDiceNadaNiCuenta() {
        for (int i = 0; i < 10; i++) assertThat(servicio.identificar("otro", "0000")).isEmpty();
        verifyNoInteractions(passwordEncoder);
    }

    // ── Entrada con PIN ─────────────────────────────────────────

    @Test
    void entrarConPin_correcto_devuelveTokenYReiniciaFallos() {
        dispositivoActivo(true);
        Empleado ana = ana();
        ana.setIntentosFallidos(2);
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("1234", "hash-e")).thenReturn(true);
        when(jwtService.generarTokenEmpleado(tpv, TipoDispositivo.TPV, 2L, "Ana", RolEmpleado.CAMARERO)).thenReturn("tok-ana");
        when(serieTicketRepository.ultimoDe("TPV1")).thenReturn(123L);

        EmpleadoSesionDto r = servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "1234"));

        assertThat(r.token()).isEqualTo("tok-ana");
        assertThat(r.serie()).isEqualTo("TPV1");
        assertThat(r.ultimoTicket()).isEqualTo(123L);
        assertThat(ana.getIntentosFallidos()).isZero();
    }

    @Test
    void entrarConPin_dispositivoSinSerie_ultimoTicketCero() {
        Sesion sinSerie = new Sesion("TPV1", 1L, TipoToken.DISPOSITIVO, 5L, null, null, null, null);
        dispositivoActivo(true);
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana()));
        when(passwordEncoder.matches("1234", "hash-e")).thenReturn(true);
        when(jwtService.generarTokenEmpleado(sinSerie, TipoDispositivo.TPV, 2L, "Ana", RolEmpleado.CAMARERO)).thenReturn("tok-ana");

        EmpleadoSesionDto r = servicio.entrarConPin(sinSerie, new LoginEmpleadoRequest(2L, "1234"));

        assertThat(r.ultimoTicket()).isZero();
        verifyNoInteractions(serieTicketRepository);
    }

    @Test
    void entrarConPin_incorrecto_devuelve401YCuentaElFallo() {
        dispositivoActivo(true);
        Empleado ana = ana();
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));

        assertThatThrownBy(() -> servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "9999")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThat(ana.getIntentosFallidos()).isEqualTo(1);
        assertThat(ana.getBloqueadoHasta()).isNull();
    }

    @Test
    void entrarConPin_tercerFallo_bloqueaYDevuelve423() {
        dispositivoActivo(true);
        Empleado ana = ana();
        ana.setIntentosFallidos(2);
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));

        assertThatThrownBy(() -> servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "9999")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.LOCKED));
        assertThat(ana.getBloqueadoHasta()).isAfter(LocalDateTime.now());
    }

    @Test
    void entrarConPin_bloqueado_devuelve423SinMirarElPin() {
        dispositivoActivo(true);
        Empleado ana = ana();
        ana.setBloqueadoHasta(LocalDateTime.now().plusSeconds(20));
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));

        assertThatThrownBy(() -> servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "1234")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.LOCKED));
        verifyNoInteractions(passwordEncoder, jwtService);
    }

    @Test
    void entrarConPin_empleadoDadoDeBaja_devuelve401() {
        dispositivoActivo(true);
        Empleado ana = ana();
        ana.setActivo(false);
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));

        assertThatThrownBy(() -> servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "1234")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verifyNoInteractions(jwtService);
    }

    @Test
    void entrarConPin_desdeDispositivoDadoDeBaja_devuelve401() {
        dispositivoActivo(false);

        assertThatThrownBy(() -> servicio.entrarConPin(tpv, new LoginEmpleadoRequest(2L, "1234")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verifyNoInteractions(empleadoRepository, jwtService);
    }

    @Test
    void cambiarPin_guardaElNuevoHashYDesbloquea() {
        Empleado ana = ana();
        ana.setBloqueadoHasta(LocalDateTime.now().plusSeconds(20));
        when(empleadoRepository.findById(2L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.encode("4321")).thenReturn("nuevo");

        servicio.cambiarPin(2L, new CambiarPinRequest("4321"));

        assertThat(ana.getPinHash()).isEqualTo("nuevo");
        assertThat(ana.getBloqueadoHasta()).isNull();
    }
}
