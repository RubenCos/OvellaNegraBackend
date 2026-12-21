package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import com.costasruben.ovellanegra.repository.RegistroFacturacionRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class VerifactuServiceTest {

    private final RegistroFacturacionRepository registros = mock(RegistroFacturacionRepository.class);
    private final RestauranteRepository restaurantes = mock(RestauranteRepository.class);
    private final VerifactuService servicio = new VerifactuService(registros, restaurantes, mock(TenantRunner.class),
            "B12345674", "Productor SL", "1.0.8", "");
    private final Restaurante casa = new Restaurante("Casa", "casa", "CASA", "h", false);

    @BeforeEach
    void setUp() {
        TenantContext.set(7L);
        ReflectionTestUtils.setField(casa, "id", 7L);
        casa.cambiarDatosFiscales("12345678Z", "Pepe Pérez", "Rúa Nova 1");
        when(restaurantes.bloquear(7L)).thenReturn(Optional.of(casa));
        when(registros.findFirstByOrderByIdDesc()).thenReturn(Optional.empty());
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
    }

    private static Ticket ticket(String numero, String subtotal, String total, LocalDate expedicion) {
        return Ticket.builder().numeroCompleto(numero).subtotal(new BigDecimal(subtotal))
                .totalConIva(new BigDecimal(total)).fechaExpedicion(expedicion).build();
    }

    private RegistroFacturacion guardado() {
        ArgumentCaptor<RegistroFacturacion> c = ArgumentCaptor.forClass(RegistroFacturacion.class);
        verify(registros).save(c.capture());
        return c.getValue();
    }

    @Test
    void primerRegistro_sinHuellaAnterior() {
        servicio.registrar(ticket("TPV1-000001", "10.00", "11.00", LocalDate.of(2026, 12, 21)));
        RegistroFacturacion r = guardado();
        assertThat(r.getTipoFactura()).isEqualTo("F2");
        assertThat(r.getHuellaAnterior()).isNull();
        assertThat(r.getCuotaTotal()).isEqualByComparingTo("1.00");
        assertThat(r.getXml()).contains("<sum1:PrimerRegistro>S</sum1:PrimerRegistro>")
                .contains("<sum1:NumeroInstalacion>7</sum1:NumeroInstalacion>");
        // La huella guardada es la de los datos guardados: se puede recalcular.
        assertThat(r.getHuella()).isEqualTo(VerifactuXml.sha256("IDEmisorFactura=12345678Z&NumSerieFactura=TPV1-000001"
                + "&FechaExpedicionFactura=21-12-2026&TipoFactura=F2&CuotaTotal=1.00&ImporteTotal=11.00&Huella="
                + "&FechaHoraHusoGenRegistro=" + r.getFechaHoraHusoGenRegistro()));
    }

    @Test
    void siguienteRegistro_cuelgaDelUltimo() {
        RegistroFacturacion previo = new RegistroFacturacion(null, OperacionRegistro.ALTA, "12345678Z", "F2", "TPV2-000009",
                LocalDate.of(2026, 12, 20), "x", BigDecimal.ONE, BigDecimal.TEN, null, "A".repeat(64), "<x/>");
        when(registros.findFirstByOrderByIdDesc()).thenReturn(Optional.of(previo));
        servicio.registrar(ticket("TPV1-000002", "10.00", "11.00", LocalDate.of(2026, 12, 21)));
        RegistroFacturacion r = guardado();
        assertThat(r.getHuellaAnterior()).isEqualTo("A".repeat(64));
        assertThat(r.getXml()).contains("<sum1:NumSerieFactura>TPV2-000009</sum1:NumSerieFactura>")
                .contains("<sum1:FechaExpedicionFactura>20-12-2026</sum1:FechaExpedicionFactura>");
    }

    @Test
    void ticketSinConexion_usaSuDiaDeExpedicionNoElDeHoy() {
        servicio.registrar(ticket("TPV1-000003", "10.00", "11.00", LocalDate.of(2026, 12, 19)));
        assertThat(guardado().getFechaExpedicion()).isEqualTo(LocalDate.of(2026, 12, 19));
    }

    @Test
    void rectificativa_esR5ConLaFacturaOriginal() {
        Ticket original = ticket("TPV1-000004", "20.00", "22.00", LocalDate.of(2026, 12, 18));
        Ticket r5 = ticket("TPV1R-000001", "-10.00", "-11.00", LocalDate.of(2026, 12, 21));
        r5.setTicketRectificado(original);
        r5.setTipoFactura("R5");
        servicio.registrar(r5);
        RegistroFacturacion r = guardado();
        assertThat(r.getTipoFactura()).isEqualTo("R5");
        assertThat(r.getImporteTotal()).isEqualByComparingTo("-11.00");
        assertThat(r.getXml()).contains("<sum1:TipoRectificativa>I</sum1:TipoRectificativa>")
                .contains("<sum1:NumSerieFactura>TPV1-000004</sum1:NumSerieFactura>")
                .contains("<sum1:FechaOperacion>18-12-2026</sum1:FechaOperacion>")
                .contains("<sum1:DescripcionOperacion>Devolución</sum1:DescripcionOperacion>");
    }

    @Test
    void ticketAntiguoSinDiaDeExpedicion_usaElDeEmision() {
        Ticket t = ticket("TPV1-000005", "1", "1.1", null);
        t.setFechaEmision(LocalDateTime.of(2026, 6, 1, 23, 50));
        assertThat(VerifactuService.fechaExpedicion(t)).isEqualTo(LocalDate.of(2026, 6, 1));
    }

    @Test
    void sinNif_noSeRegistra() {
        Restaurante sinNif = new Restaurante("S", "s", "S", "h", false);
        when(restaurantes.bloquear(7L)).thenReturn(Optional.of(sinNif));
        servicio.registrar(ticket("TPV1-000006", "10.00", "11.00", LocalDate.now()));
        verify(registros, never()).save(any());
    }
}
