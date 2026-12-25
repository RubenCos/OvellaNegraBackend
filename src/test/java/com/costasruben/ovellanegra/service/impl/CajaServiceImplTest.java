package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoMovimiento;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.exception.MesasAbiertasException;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CajaServiceImplTest {

    @Mock private PagoRepository pagoRepository;
    @Mock private CierreCajaRepository cierreCajaRepository;
    @Mock private MovimientoCajaRepository movimientoRepository;
    @Mock private MesaRepository mesaRepository;
    @Mock private LineaComandaRepository lineaComandaRepository;
    @Mock private RestauranteRepository restauranteRepository;

    @Mock private com.costasruben.ovellanegra.repository.DispositivoRepository dispositivos;
    @Mock private com.costasruben.ovellanegra.tenant.DispositivosCaidos caidos;

    private CajaServiceImpl cajaService;
    private final Restaurante restaurante = new Restaurante("R", "r", "R", "hash", false);
    private List<Pago> pagos = new ArrayList<>();
    private List<MovimientoCaja> movimientos = new ArrayList<>();
    private List<Mesa> mesasAbiertas = new ArrayList<>();

    @BeforeEach
    void preparar() {
        cajaService = new CajaServiceImpl(pagoRepository, cierreCajaRepository, movimientoRepository,
                mesaRepository, lineaComandaRepository, restauranteRepository, JsonMapper.builder().build(), dispositivos, caidos);
        TenantContext.set(1L);
        when(restauranteRepository.findById(1L)).thenReturn(Optional.of(restaurante));
        when(restauranteRepository.bloquear(1L)).thenReturn(Optional.of(restaurante));
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.empty());
        when(cierreCajaRepository.ultimoNumero()).thenReturn(0L);
        when(pagoRepository.findByFechaBetweenConTicketYMesa(any(), any())).thenAnswer(i -> pagos);
        when(movimientoRepository.findByFechaBetweenOrderByFechaAsc(any(), any())).thenAnswer(i -> movimientos);
        when(mesaRepository.findAbiertas(EstadoMesa.LIBRE)).thenAnswer(i -> mesasAbiertas);
        when(cierreCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(movimientoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private Pago pago(String importe, String metodo, String iva, String empleado) {
        Mesa mesa = Mesa.builder().id(1L).numero(5).capacidad(4).build();
        Ticket ticket = Ticket.builder().id(10L).mesa(mesa).ivaPorc(iva == null ? null : new BigDecimal(iva)).build();
        return Pago.builder().id(100L).ticket(ticket).importe(new BigDecimal(importe))
                .metodoPago(metodo).empleadoNombre(empleado).fecha(LocalDateTime.now()).build();
    }

    private Pago pagoEfectivo(String importe) { return pago(importe, "EFECTIVO", "10.00", "Ana"); }

    private MovimientoCaja movimiento(TipoMovimiento tipo, String importe) {
        return MovimientoCaja.builder().id(1L).tipo(tipo).importe(new BigDecimal(importe)).concepto("x")
                .empleadoNombre("Ana").fecha(LocalDateTime.now()).build();
    }

    private CerrarCajaRequest cierre(String efectivoContado, String fondoCaja) {
        return new CerrarCajaRequest(efectivoContado == null ? null : new BigDecimal(efectivoContado),
                new BigDecimal(fondoCaja), "Ana", null);
    }

    private void como(TipoToken tipo, RolEmpleado rol) {
        Sesion s = new Sesion("x", 1L, tipo, 5L, "TPV1", tipo == TipoToken.EMPLEADO ? 2L : null,
                tipo == TipoToken.EMPLEADO ? "Luis" : null, rol);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(s, null, List.of()));
    }

    // ── Descuadre ──────────────────────────────────────────────

    @Test
    void cerrarCaja_restaFondoCajaDelDescuadre() {
        pagos.add(pagoEfectivo("8.80"));
        CierreCajaDto dto = cajaService.cerrarCaja(cierre("150.00", "50.00"));
        assertThat(dto.getFondoCaja()).isEqualByComparingTo("50.00");
        assertThat(dto.getEfectivoEsperado()).isEqualByComparingTo("58.80");
        assertThat(dto.getDescuadre()).isEqualByComparingTo("91.20");
    }

    @Test
    void cerrarCaja_fondoCajaMayorQueSobrante_descuadreNegativo() {
        pagos.add(pagoEfectivo("8.80"));
        assertThat(cajaService.cerrarCaja(cierre("45.00", "50.00")).getDescuadre()).isEqualByComparingTo("-13.80");
    }

    @Test
    void cerrarCaja_cuentaEntradasYSalidasDeEfectivo() {
        pagos.add(pagoEfectivo("100.00"));
        movimientos.add(movimiento(TipoMovimiento.SALIDA, "20.00"));   // proveedor del pan
        movimientos.add(movimiento(TipoMovimiento.ENTRADA, "5.00"));   // cambio
        // esperado = 50 fondo + 100 cobros + 5 − 20 = 135
        CierreCajaDto dto = cajaService.cerrarCaja(cierre("135.00", "50.00"));
        assertThat(dto.getEntradas()).isEqualByComparingTo("5.00");
        assertThat(dto.getSalidas()).isEqualByComparingTo("20.00");
        assertThat(dto.getEfectivoEsperado()).isEqualByComparingTo("135.00");
        assertThat(dto.getDescuadre()).isEqualByComparingTo("0.00");
    }

    // ── Recuento por billetes y monedas ─────────────────────────

    @Test
    void cerrarCaja_conRecuento_calculaElEfectivoContado() {
        pagos.add(pagoEfectivo("8.80"));
        CerrarCajaRequest req = cierre(null, "50.00");
        req.setRecuento(Map.of("50", 1, "5", 1, "2", 1, "0.50", 3, "0,20", 1, "0.10", 1, "1", 0));
        CierreCajaDto dto = cajaService.cerrarCaja(req);
        assertThat(dto.getEfectivoContado()).isEqualByComparingTo("58.80");
        assertThat(dto.getDescuadre()).isEqualByComparingTo("0.00");
        // Se guarda normalizado y sin las denominaciones a 0.
        assertThat(dto.getRecuento()).containsEntry("0.50", 3).containsEntry("0.20", 1).doesNotContainKey("1");
    }

    @Test
    void cerrarCaja_recuentoQueNoCoincideConElContado_400() {
        CerrarCajaRequest req = cierre("60.00", "50.00");
        req.setRecuento(Map.of("50", 1));
        assertThatThrownBy(() -> cajaService.cerrarCaja(req))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("El recuento suma 50.00");
        verify(cierreCajaRepository, never()).save(any());
    }

    @Test
    void cerrarCaja_denominacionQueNoEsDeEuro_400() {
        CerrarCajaRequest req = cierre(null, "50.00");
        req.setRecuento(Map.of("3", 2));
        assertThatThrownBy(() -> cajaService.cerrarCaja(req))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("no es un billete ni una moneda");
    }

    @Test
    void cerrarCaja_sinContadoNiRecuento_400() {
        assertThatThrownBy(() -> cajaService.cerrarCaja(cierre(null, "50.00")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Indica el efectivo contado");
    }

    // ── Mesas abiertas ─────────────────────────────────────────

    @Test
    void cerrarCaja_conMesasAbiertas_sinForzar_lanza409ConLasMesas() {
        Zona terraza = new Zona("Terraza", 0);
        mesasAbiertas.add(Mesa.builder().id(3L).numero(7).zona(terraza).estado(EstadoMesa.OCUPADA).build());
        assertThatThrownBy(() -> cajaService.cerrarCaja(cierre("50.00", "50.00")))
                .isInstanceOfSatisfying(MesasAbiertasException.class, e -> {
                    assertThat(e.getMessage()).isEqualTo("Queda 1 mesa abierta.");
                    assertThat(e.getMesas()).containsExactly(new MesaAbiertaDto(7, "Terraza", EstadoMesa.OCUPADA));
                });
        verify(cierreCajaRepository, never()).save(any());
    }

    @Test
    void cerrarCaja_conMesasAbiertas_forzado_quedaConstanciaEnElZ() {
        como(TipoToken.EMPLEADO, RolEmpleado.ENCARGADO);
        mesasAbiertas.add(Mesa.builder().id(3L).numero(7).estado(EstadoMesa.ESPERANDO_COBRO).build());
        CerrarCajaRequest req = cierre("50.00", "50.00");
        req.setForzar(true);
        CierreCajaDto dto = cajaService.cerrarCaja(req);
        assertThat(dto.getMesasAbiertas()).isEqualTo(1);
        assertThat(dto.getForzadoPor()).isEqualTo("Luis");
    }

    // ── Z numerado e inmutable ──────────────────────────────────

    @Test
    void cerrarCaja_numeraElZDetrasDelUltimo_yBloqueaElRestaurante() {
        when(cierreCajaRepository.ultimoNumero()).thenReturn(41L);
        CierreCajaDto dto = cajaService.cerrarCaja(cierre("50.00", "50.00"));
        assertThat(dto.getNumero()).isEqualTo(42L);
        verify(restauranteRepository).bloquear(1L);
    }

    @Test
    void cerrarCaja_congelaElInforme_unCobroPosteriorNoCambiaElZ() {
        pagos.add(pagoEfectivo("8.80"));
        ArgumentCaptor<CierreCaja> guardado = ArgumentCaptor.forClass(CierreCaja.class);
        cajaService.cerrarCaja(cierre("58.80", "50.00"));
        verify(cierreCajaRepository).save(guardado.capture());

        pagos.add(pagoEfectivo("99.00")); // llega un cobro después del cierre
        when(cierreCajaRepository.findById(9L)).thenReturn(Optional.of(guardado.getValue()));
        CierreCajaDto z = cajaService.obtenerCierre(9L);

        assertThat(z.getInforme().getTotalEfectivo()).isEqualByComparingTo("8.80");
        assertThat(z.getInforme().getPagos()).hasSize(1);
        assertThat(z.getTotalGeneral()).isEqualByComparingTo("8.80");
    }

    @Test
    void obtenerCierre_inexistente_lanzaNoEncontrado() {
        when(cierreCajaRepository.findById(5L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> cajaService.obtenerCierre(5L)).isInstanceOf(jakarta.persistence.EntityNotFoundException.class);
    }

    // ── Informe X ──────────────────────────────────────────────

    @Test
    void informe_desglosaElIvaPorTipoSobreElTotal() {
        pagos.add(pago("11.00", "EFECTIVO", "10.00", "Ana"));
        pagos.add(pago("22.00", "TARJETA", "10.00", "Luis"));
        pagos.add(pago("12.10", "TARJETA", "21.00", "Luis"));
        pagos.add(pago("5.50", "BIZUM", null, "Ana")); // sin tipo: 10 %
        InformeCajaDto x = cajaService.obtenerInformeHoy();
        assertThat(x.getIvas()).containsExactly(
                new IvaDto(new BigDecimal("10.00"), new BigDecimal("35.00"), new BigDecimal("3.50"), new BigDecimal("38.50")),
                new IvaDto(new BigDecimal("21.00"), new BigDecimal("10.00"), new BigDecimal("2.10"), new BigDecimal("12.10")));
    }

    @Test
    void informe_sumaVentasPorEmpleado() {
        pagos.add(pago("10.00", "EFECTIVO", "10.00", "Ana"));
        pagos.add(pago("5.00", "TARJETA", "10.00", "Ana"));
        pagos.add(pago("7.00", "TARJETA", "10.00", null));
        assertThat(cajaService.obtenerInformeHoy().getPorEmpleado()).containsExactly(
                new VentasEmpleadoDto("Administración", 1, new BigDecimal("7.00")),
                new VentasEmpleadoDto("Ana", 2, new BigDecimal("15.00")));
    }

    @Test
    void informe_efectivoNetoYProximoZ() {
        when(cierreCajaRepository.ultimoNumero()).thenReturn(3L);
        pagos.add(pagoEfectivo("30.00"));
        movimientos.add(movimiento(TipoMovimiento.SALIDA, "12.50"));
        InformeCajaDto x = cajaService.obtenerInformeHoy();
        assertThat(x.getEfectivoNeto()).isEqualByComparingTo("17.50");
        assertThat(x.getProximoZ()).isEqualTo(4L);
        assertThat(x.isCiego()).isFalse();
    }

    // ── Arqueo ciego ───────────────────────────────────────────

    @Test
    void arqueoCiego_alEncargadoLeOcultaElEfectivo() {
        restaurante.setArqueoCiego(true);
        como(TipoToken.EMPLEADO, RolEmpleado.ENCARGADO);
        pagos.add(pagoEfectivo("30.00"));
        pagos.add(pago("20.00", "TARJETA", "10.00", "Ana"));
        InformeCajaDto x = cajaService.obtenerInformeHoy();
        assertThat(x.isCiego()).isTrue();
        assertThat(x.getTotalEfectivo()).isNull();
        assertThat(x.getTotalGeneral()).isNull();
        assertThat(x.getEfectivoNeto()).isNull();
        assertThat(x.getPagos()).isNull();
        assertThat(x.getIvas()).isNull();
        assertThat(x.getTotalTarjeta()).isEqualByComparingTo("20.00"); // lo que no es efectivo, sí
    }

    @Test
    void arqueoCiego_alDuenoSeLoEnsenaTodo() {
        restaurante.setArqueoCiego(true);
        como(TipoToken.ADMIN, null);
        pagos.add(pagoEfectivo("30.00"));
        InformeCajaDto x = cajaService.obtenerInformeHoy();
        assertThat(x.isCiego()).isFalse();
        assertThat(x.getTotalEfectivo()).isEqualByComparingTo("30.00");
    }

    @Test
    void guardarConfig_activaElArqueoCiego() {
        assertThat(cajaService.guardarConfig(new CajaConfigDto(true)).arqueoCiego()).isTrue();
        assertThat(restaurante.isArqueoCiego()).isTrue();
        assertThat(cajaService.obtenerConfig().arqueoCiego()).isTrue();
    }

    // ── Movimientos ────────────────────────────────────────────

    @Test
    void registrarMovimiento_firmaElEmpleadoDelTpv() {
        como(TipoToken.EMPLEADO, RolEmpleado.ENCARGADO);
        MovimientoCajaDto m = cajaService.registrarMovimiento(
                new MovimientoCajaRequest(TipoMovimiento.SALIDA, new BigDecimal("20"), "  Proveedor pan "));
        assertThat(m.empleado()).isEqualTo("Luis");
        assertThat(m.concepto()).isEqualTo("Proveedor pan");
        assertThat(m.importe()).isEqualByComparingTo("20.00");
    }

    @Test
    void registrarMovimiento_desdeElBackoffice_firmaAdministracion() {
        como(TipoToken.ADMIN, null);
        MovimientoCajaDto m = cajaService.registrarMovimiento(
                new MovimientoCajaRequest(TipoMovimiento.ENTRADA, new BigDecimal("50"), "Cambio"));
        assertThat(m.empleado()).isEqualTo("Administración");
    }

    private static com.costasruben.ovellanegra.entities.Dispositivo equipo(long id, String nombre, com.costasruben.ovellanegra.enums.TipoDispositivo tipo) {
        var d = new com.costasruben.ovellanegra.entities.Dispositivo(nombre, tipo, nombre);
        org.springframework.test.util.ReflectionTestUtils.setField(d, "id", id);
        return d;
    }

    @Test
    void laCajaAbierta_avisaDeOtroTpvSinConexion_peroNoDeLaCocinaNiDeLosCaidosDeAntes() {
        LocalDateTime ahora = LocalDateTime.now();
        CierreCaja anterior = new CierreCaja();
        anterior.setFechaFin(ahora.minusHours(3));
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.of(anterior));
        when(caidos.desde()).thenReturn(java.util.Map.of(1L, ahora.minusHours(1), 2L, ahora.minusHours(1), 3L, ahora.minusDays(2)));
        when(dispositivos.findAllByOrderByFechaAltaAsc()).thenReturn(List.of(equipo(1, "Terraza", com.costasruben.ovellanegra.enums.TipoDispositivo.TPV),
                equipo(2, "Cocina", com.costasruben.ovellanegra.enums.TipoDispositivo.COCINA), equipo(3, "Viejo", com.costasruben.ovellanegra.enums.TipoDispositivo.TPV),
                equipo(4, "Barra", com.costasruben.ovellanegra.enums.TipoDispositivo.TPV)));
        assertThat(cajaService.obtenerInformeHoy().getSinConexion()).extracting(com.costasruben.ovellanegra.dto.DispositivoCaidoDto::nombre).containsExactly("Terraza");
    }
}
