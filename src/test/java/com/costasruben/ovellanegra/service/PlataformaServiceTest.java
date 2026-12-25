package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.EstadoAccesoCache;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PlataformaServiceTest {

    // bcrypt real con coste bajo: así se comprueba de verdad que el hash guardado casa con el PIN devuelto.
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final RestauranteRepository repo = mock(RestauranteRepository.class);
    private final JwtService jwt = mock(JwtService.class);
    private final ZonaService zonas = mock(ZonaService.class);
    private final AccesoService acceso = mock(AccesoService.class);
    private final TenantRunner tenantRunner = mock(TenantRunner.class);
    private final EstadoAccesoCache estado = mock(EstadoAccesoCache.class);
    private final com.costasruben.ovellanegra.repository.ContactoRestauranteRepository contactos = mock(com.costasruben.ovellanegra.repository.ContactoRestauranteRepository.class);
    private final DemoService demo = mock(DemoService.class);

    private PlataformaService servicio(String usuario, String hash) {
        return new PlataformaService(repo, encoder, jwt, zonas, acceso, tenantRunner, estado, contactos, demo, new IntentosPin(), usuario, hash);
    }

    private final PlataformaService servicio = servicio("operador", encoder.encode("secreta"));

    private Restaurante casa(long id) {
        Restaurante r = new Restaurante("Casa", "casa", "CASA", "h", true);
        ReflectionTestUtils.setField(r, "id", id);
        when(repo.findById(id)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void login_correcto_devuelveTokenDePlataforma() {
        when(jwt.generarTokenPlataforma("operador")).thenReturn("jwt");
        assertThat(servicio.login(new LoginPlataformaRequest("operador", "secreta")).token()).isEqualTo("jwt");
    }

    @Test
    void login_conUsuarioOPasswordMalos_devuelve401() {
        assertThatThrownBy(() -> servicio.login(new LoginPlataformaRequest("operador", "otra")))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThatThrownBy(() -> servicio.login(new LoginPlataformaRequest("intruso", "secreta")))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(jwt, never()).generarTokenPlataforma(any());
    }

    @Test
    void login_tras5Fallos_quedaBloqueadoAunqueLuegoAcierte() {
        for (int i = 1; i < PlataformaService.MAX_INTENTOS; i++) {
            assertThatThrownBy(() -> servicio.login(new LoginPlataformaRequest("operador", "x")))
                    .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThatThrownBy(() -> servicio.login(new LoginPlataformaRequest("operador", "x")))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.LOCKED);
        assertThatThrownBy(() -> servicio.login(new LoginPlataformaRequest("operador", "secreta")))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.LOCKED);
    }

    @Test
    void login_sinCredencialesConfiguradas_devuelve401() {
        assertThatThrownBy(() -> servicio("", "").login(new LoginPlataformaRequest("operador", "secreta")))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void crear_guardaCodigoEnMayusculasYCreaLaZonaSala() {
        when(repo.save(any())).thenAnswer(inv -> {
            Restaurante r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", 3L);
            return r;
        });
        RestauranteDto dto = servicio.crear(new CrearRestauranteRequest("Casa Pepe", "casa-pepe", "pepe", "1234", false, null, null, null, null));
        assertThat(dto.codigo()).isEqualTo("PEPE");
        assertThat(dto.activo()).isTrue();
        assertThat(dto.fechaAlta()).isNotNull();
        verify(zonas).crearZonaPorDefecto(3L);
    }

    @Test
    void crear_conCodigoDuplicado_falla() {
        when(repo.existsByCodigoIgnoreCase("pepe")).thenReturn(true);
        assertThatThrownBy(() -> servicio.crear(new CrearRestauranteRequest("Casa Pepe", "casa-pepe", "pepe", "1234", false, null, null, null, null)))
                .isInstanceOf(RestauranteException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void listar_juntaLosContadoresDeCadaRestaurante() {
        Restaurante a = casa(1L);
        Restaurante b = new Restaurante("Otro", "otro", "OTRO", "h", false);
        ReflectionTestUtils.setField(b, "id", 2L);
        LocalDateTime ayer = LocalDateTime.now().minusDays(1);
        when(repo.findAllByOrderByNombreAsc()).thenReturn(List.of(a, b));
        when(repo.contarDispositivosActivos()).thenReturn(List.<Object[]>of(new Object[]{1L, 3L}));
        when(repo.contarEmpleadosActivos()).thenReturn(List.<Object[]>of(new Object[]{1L, 7L}));
        when(repo.ultimaComanda()).thenReturn(List.<Object[]>of(new Object[]{1L, Timestamp.valueOf(ayer)}));

        List<RestauranteDto> lista = servicio.listar();
        assertThat(lista.get(0).dispositivosActivos()).isEqualTo(3);
        assertThat(lista.get(0).empleadosActivos()).isEqualTo(7);
        assertThat(lista.get(0).ultimaActividad()).isEqualTo(ayer);
        assertThat(lista.get(1).dispositivosActivos()).isZero();
        assertThat(lista.get(1).ultimaActividad()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void detalle_traeLosDispositivosDentroDelTenant() {
        Restaurante a = casa(1L);
        when(repo.findAllByOrderByNombreAsc()).thenReturn(List.of(a));
        when(tenantRunner.enTenant(eq(1L), any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        RestauranteDetalleDto d = servicio.detalle(1L);
        assertThat(d.restaurante().id()).isEqualTo(1L);
        verify(tenantRunner).enTenant(eq(1L), any(Supplier.class));
    }

    @Test
    void detalle_deRestauranteInexistente_falla() {
        when(repo.findAllByOrderByNombreAsc()).thenReturn(List.of());
        assertThatThrownBy(() -> servicio.detalle(9L)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void suspenderYReactivar_guardanMotivoYFechaEInvalidanLaCache() {
        Restaurante r = casa(1L);
        RestauranteDto suspendido = servicio.suspender(1L, "Impago");
        assertThat(suspendido.activo()).isFalse();
        assertThat(r.getMotivoSuspension()).isEqualTo("Impago");
        assertThat(r.getSuspendidoDesde()).isNotNull();

        RestauranteDto activo = servicio.reactivar(1L);
        assertThat(activo.activo()).isTrue();
        assertThat(r.getMotivoSuspension()).isNull();
        verify(estado, times(2)).invalidarRestaurante(1L);
    }

    @Test
    void suspender_restauranteInexistente_falla() {
        when(repo.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.suspender(9L, "x")).isInstanceOf(EntityNotFoundException.class);
        verify(estado, never()).invalidarRestaurante(any());
    }

    @Test
    void restablecerPin_devuelve6CifrasYGuardaSuHash() {
        Restaurante r = casa(1L);
        String pin = servicio.restablecerPin(1L, null).pin();
        assertThat(pin).matches("\\d{6}");
        assertThat(encoder.matches(pin, r.getPinHash())).isTrue();
    }

    @Test
    void restablecerPin_conElElegido_guardaEse() {
        Restaurante r = casa(1L);
        assertThat(servicio.restablecerPin(1L, "2468").pin()).isEqualTo("2468");
        assertThat(encoder.matches("2468", r.getPinHash())).isTrue();
    }

    @Test
    void demo_conNif_noSeCreaNiLoAdmiteDespues() {
        assertThatThrownBy(() -> servicio.crear(new CrearRestauranteRequest("Demo", "demo", "demo", "1234", false,
                "B12345674", null, null, true))).isInstanceOf(RestauranteException.class).hasMessageContaining("demo");
        verify(repo, never()).save(any());
        Restaurante r = casa(1L);
        r.marcarDemo();
        assertThatThrownBy(() -> servicio.cambiarDatosFiscales(1L, new DatosFiscalesRequest("B12345674", "Demo SL", "Rúa 1")))
                .isInstanceOf(RestauranteException.class);
        assertThat(r.getNif()).isNull();
    }

    @Test
    void cambiarModulos_activaElInventario() {
        Restaurante r = casa(1L);
        r.setInventarioHabilitado(false);
        assertThat(servicio.cambiarModulos(1L, new ModulosConfigDto(true)).isInventario()).isTrue();
        assertThat(r.isInventarioHabilitado()).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void activarDispositivo_vaPorElTenantDelRestaurante() {
        casa(1L);
        when(tenantRunner.enTenant(eq(1L), any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        servicio.activarDispositivo(1L, 4L, false);
        verify(acceso).activarDispositivo(4L, false);
    }

    @Test
    void activarDispositivo_deRestauranteInexistente_falla() {
        when(repo.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.activarDispositivo(9L, 4L, false)).isInstanceOf(EntityNotFoundException.class);
        verifyNoInteractions(acceso);
    }

    @Test
    void crear_conNif_loNormalizaYUsaElNombreSiNoHayRazonSocial() {
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        RestauranteDto dto = servicio.crear(new CrearRestauranteRequest("Casa Pepe", "casa-pepe", "pepe", "1234", false,
                "b-12345674", " ", null, null));
        assertThat(dto.nif()).isEqualTo("B12345674");
        assertThat(dto.razonSocial()).isEqualTo("Casa Pepe");
    }

    @Test
    void crear_conNifInvalido_falla() {
        assertThatThrownBy(() -> servicio.crear(new CrearRestauranteRequest("Casa Pepe", "casa-pepe", "pepe", "1234", false,
                "B12345675", "Casa Pepe SL", null, null)))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("NIF");
        verify(repo, never()).save(any());
    }

    @Test
    void cambiarDatosFiscales_validaYGuarda() {
        Restaurante r = casa(1L);
        servicio.cambiarDatosFiscales(1L, new DatosFiscalesRequest("12345678z", " Pepe Pérez ", "Rúa Nova 1"));
        assertThat(r.getNif()).isEqualTo("12345678Z");
        assertThat(r.getRazonSocial()).isEqualTo("Pepe Pérez");
        assertThatThrownBy(() -> servicio.cambiarDatosFiscales(1L, new DatosFiscalesRequest("12345678A", "X", "Y")))
                .isInstanceOf(RestauranteException.class);
        assertThat(r.getNif()).isEqualTo("12345678Z");
    }

    private static final DatosFiscalesRequest FISCAL = new DatosFiscalesRequest("B12345674", "Casa SL", "Rúa 1");

    @Test
    void cambiarDatosFiscales_conElNifDeOtroLocal_numeraAparte() {
        Restaurante r = casa(7L);
        when(repo.existsByNifAndPrefijoSerieIsNullAndIdNot("B12345674", 7L)).thenReturn(true);
        servicio.cambiarDatosFiscales(7L, FISCAL);
        assertThat(r.serie("TPV1")).isEqualTo("L7TPV1");
        assertThat(r.serie("L7TPV1")).isEqualTo("L7TPV1");
    }

    @Test
    void cambiarDatosFiscales_conElNifQueOtroUsoAntes_tambienNumeraAparte() {
        Restaurante r = casa(7L);
        when(repo.facturasDeOtroCon("B12345674", 7L)).thenReturn(3L);
        servicio.cambiarDatosFiscales(7L, FISCAL);
        assertThat(r.getPrefijoSerie()).isEqualTo("L7");
    }

    @Test
    void cambiarDatosFiscales_conNifCompartidoYEquiposYaNumerando_noCambiaNada() {
        Restaurante r = casa(7L);
        when(repo.existsByNifAndPrefijoSerieIsNullAndIdNot("B12345674", 7L)).thenReturn(true);
        when(repo.contarDispositivosActivos()).thenReturn(List.<Object[]>of(new Object[]{7L, 1L}));
        assertThatThrownBy(() -> servicio.cambiarDatosFiscales(7L, FISCAL))
                .isInstanceOf(RestauranteException.class).hasMessageContaining("regístralos de nuevo");
        assertThat(r.getNif()).isNull();
        assertThat(r.serie("TPV1")).isEqualTo("TPV1");
    }

    @Test
    void cambiarDatosFiscales_conNifPropio_sigueSinPrefijoAunqueTengaEquipos() {
        Restaurante r = casa(7L);
        when(repo.contarDispositivosActivos()).thenReturn(List.<Object[]>of(new Object[]{7L, 1L}));
        servicio.cambiarDatosFiscales(7L, FISCAL);
        assertThat(r.getPrefijoSerie()).isNull();
    }
}
