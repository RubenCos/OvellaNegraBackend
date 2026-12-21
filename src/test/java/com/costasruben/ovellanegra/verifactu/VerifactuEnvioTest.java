package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import com.costasruben.ovellanegra.repository.RegistroFacturacionRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.costasruben.ovellanegra.verifactu.VerifactuXml.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VerifactuEnvioTest {

    private final RegistroFacturacionRepository registros = mock(RegistroFacturacionRepository.class);
    private final RestauranteRepository restaurantes = mock(RestauranteRepository.class);
    private final TenantRunner tenantRunner = mock(TenantRunner.class);
    private final Reloj reloj = new Reloj();
    private final List<RegistroFacturacion> pendientes = new ArrayList<>();
    private SimuladorAeat aeat;
    private VerifactuEnvio envio;

    /** Reloj que avanza a mano. */
    static final class Reloj extends Clock {
        Instant ahora = Instant.parse("2026-12-21T10:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return ahora; }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        aeat = new SimuladorAeat();
        envio = new VerifactuEnvio(registros, restaurantes, tenantRunner, aeat.url(), HttpClient.newHttpClient(), reloj);
        when(tenantRunner.enTenant(eq(1L), any())).thenAnswer(inv -> ((Supplier<Object>) inv.getArgument(1)).get());
        Restaurante casa = new Restaurante("Casa", "casa", "CASA", "h", false);
        casa.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        when(restaurantes.findById(1L)).thenReturn(Optional.of(casa));
        when(registros.restaurantesConPendientes()).thenReturn(List.of(1L));
        when(registros.findByEstadoOrderByIdAsc(eq(EstadoRegistro.PENDIENTE), any()))
                .thenAnswer(inv -> pendientes.stream().filter(g -> g.getEstado() == EstadoRegistro.PENDIENTE).toList());
        when(registros.findAllById(any())).thenAnswer(inv -> {
            List<Long> ids = new ArrayList<>();
            ((Iterable<Long>) inv.getArgument(0)).forEach(ids::add);
            return pendientes.stream().filter(g -> ids.contains(g.getId())).toList();
        });
    }

    @AfterEach
    void parar() {
        aeat.close();
    }

    /** Registro encadenado al último de la lista, con XML válido (o sin NIF de productor si {@code valido} es false). */
    private RegistroFacturacion registro(String numSerie, boolean valido) {
        RegistroFacturacion previo = pendientes.isEmpty() ? null : pendientes.getLast();
        Anterior anterior = previo == null ? null
                : new Anterior(new IdFactura("12345678Z", previo.getNumSerieFactura(), previo.getFechaExpedicion()), previo.getHuella());
        Alta a = new Alta(new IdFactura("12345678Z", numSerie, LocalDate.of(2026, 12, 21)), "Pepe Pérez", null, "F2", Relacion.NINGUNA,
                "Servicio de restauración", BigDecimal.TEN, new BigDecimal("10.00"), new BigDecimal("1.00"),
                new BigDecimal("11.00"), anterior, new Sistema("Productor SL", valido ? "B12345674" : "", "1.0.8", "1"),
                "2026-12-21T11:00:00+01:00");
        String huella = VerifactuXml.huella(a);
        RegistroFacturacion g = new RegistroFacturacion(null, OperacionRegistro.ALTA, "12345678Z", "F2", numSerie, a.factura().fecha(),
                a.fechaHoraHuso(), a.cuota(), a.importeTotal(), anterior == null ? null : anterior.huella(), huella,
                VerifactuXml.registroAlta(a, huella));
        ReflectionTestUtils.setField(g, "id", (long) pendientes.size() + 1);
        pendientes.add(g);
        return g;
    }

    @Test
    void loteAceptado_quedanAceptadosConCsv_yRespetaElTiempoDeEspera() {
        RegistroFacturacion a = registro("TPV1-000001", true), b = registro("TPV1-000002", true);
        envio.enviarPendientes();
        assertThat(aeat.recibidos).hasSize(1);
        assertThat(List.of(a, b)).allSatisfy(g -> {
            assertThat(g.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
            assertThat(g.getCsv()).isEqualTo("SIM1");
        });

        RegistroFacturacion c = registro("TPV1-000003", true);
        reloj.ahora = reloj.ahora.plusSeconds(59);
        envio.enviarPendientes();
        assertThat(aeat.recibidos).hasSize(1);
        assertThat(c.getEstado()).isEqualTo(EstadoRegistro.PENDIENTE);

        reloj.ahora = reloj.ahora.plusSeconds(2);
        envio.enviarPendientes();
        assertThat(aeat.recibidos).hasSize(2);
        assertThat(aeat.recibidos.get(1)).contains("TPV1-000003").doesNotContain("TPV1-000001");
        assertThat(c.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
    }

    /** Anulación de una factura, encadenada al último registro. */
    private RegistroFacturacion anulacion(String numSerie, boolean sinRegistroPrevio) {
        RegistroFacturacion previo = pendientes.getLast();
        Anulacion a = new Anulacion(new IdFactura("12345678Z", numSerie, LocalDate.of(2026, 12, 21)), sinRegistroPrevio, false,
                new Anterior(new IdFactura("12345678Z", previo.getNumSerieFactura(), previo.getFechaExpedicion()), previo.getHuella()),
                new Sistema("Productor SL", "B12345674", "1.0.9", "1"), "2026-12-21T11:05:00+01:00");
        String huella = VerifactuXml.huella(a);
        RegistroFacturacion g = new RegistroFacturacion(null, OperacionRegistro.ANULACION, "12345678Z", "F2", numSerie,
                a.factura().fecha(), a.fechaHoraHuso(), BigDecimal.ONE, new BigDecimal("11.00"), previo.getHuella(), huella,
                VerifactuXml.registroAnulacion(a, huella));
        ReflectionTestUtils.setField(g, "id", (long) pendientes.size() + 1);
        pendientes.add(g);
        return g;
    }

    @Test
    void altaYAnulacionDeLaMismaFacturaEnUnEnvio_cadaUnaConSuResultado() {
        RegistroFacturacion alta = registro("TPV1-000001", true);
        // Mal a propósito: dice que la AEAT no tiene la factura, y el alta va delante en el mismo envío.
        RegistroFacturacion baja = anulacion("TPV1-000001", true);
        envio.enviarPendientes();
        assertThat(aeat.recibidos).hasSize(1);
        assertThat(alta.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
        assertThat(baja.getEstado()).isEqualTo(EstadoRegistro.RECHAZADO);
        assertThat(baja.getError()).startsWith("3000:");
    }

    @Test
    void anulacionDeUnaFacturaQueLaAeatTiene_quedaAceptada() {
        registro("TPV1-000001", true);
        RegistroFacturacion baja = anulacion("TPV1-000001", false);
        envio.enviarPendientes();
        assertThat(baja.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
        assertThat(aeat.facturas).containsEntry("TPV1-000001", "Anulada");
    }

    @Test
    void reenvioDeUnaAnulacionYaHecha_cuentaComoAceptada_peroNoSiLaFacturaSigueDeAlta() {
        registro("TPV1-000001", true);
        RegistroFacturacion baja = anulacion("TPV1-000001", false);
        VerifactuEnvio.aplicar(baja, new Linea("TPV1-000001", "Anulacion", "Incorrecto", "3001", "Ya dado de baja", null), "C");
        assertThat(baja.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
        VerifactuEnvio.aplicar(baja, new Linea("TPV1-000001", "Anulacion", "Incorrecto", "3000", "Duplicado", "Correcta"), "C");
        assertThat(baja.getEstado()).isEqualTo(EstadoRegistro.RECHAZADO);
    }

    @Test
    void parcialmenteCorrecto_elIncorrectoQuedaRechazadoConSuCodigo() {
        RegistroFacturacion a = registro("TPV1-000001", true), b = registro("TPV1-000002", true);
        aeat.incorrectos = Set.of("TPV1-000002");
        envio.enviarPendientes();
        assertThat(a.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
        assertThat(b.getEstado()).isEqualTo(EstadoRegistro.RECHAZADO);
        assertThat(b.getError()).startsWith("1100:");
        assertThat(b.getCsv()).isNull();
    }

    @Test
    void envioQueNoCumpleElEsquema_siguePendienteConElMotivo_yEsperaAntesDeReintentar() {
        RegistroFacturacion a = registro("TPV1-000001", false);
        envio.enviarPendientes();
        assertThat(a.getEstado()).isEqualTo(EstadoRegistro.PENDIENTE);
        assertThat(a.getIntentos()).isEqualTo(1);
        assertThat(a.getError()).contains("4102");

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(10));
        envio.enviarPendientes();
        assertThat(aeat.recibidos).hasSize(1);
    }

    @Test
    void aeatCaida_siguePendienteYSeReintentaAlMinuto() {
        RegistroFacturacion a = registro("TPV1-000001", true);
        aeat.caido = true;
        envio.enviarPendientes();
        assertThat(a.getEstado()).isEqualTo(EstadoRegistro.PENDIENTE);
        assertThat(a.getIntentos()).isEqualTo(1);

        aeat.caido = false;
        reloj.ahora = reloj.ahora.plusSeconds(61);
        envio.enviarPendientes();
        assertThat(a.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
    }

    @Test
    void sinUrl_noEnviaNada() {
        new VerifactuEnvio(registros, restaurantes, tenantRunner, "", HttpClient.newHttpClient(), reloj).enviarPendientes();
        verifyNoInteractions(registros);
    }

    @Test
    void reenvioDeUnRegistroQueLaAeatYaTenia_cuentaComoAceptado() {
        RegistroFacturacion g = registro("TPV1-000001", true);
        VerifactuEnvio.aplicar(g, new Linea("TPV1-000001", "Alta", "Incorrecto", "3000", "Registro duplicado", "Correcta"), "C");
        assertThat(g.getEstado()).isEqualTo(EstadoRegistro.ACEPTADO);
    }
}
