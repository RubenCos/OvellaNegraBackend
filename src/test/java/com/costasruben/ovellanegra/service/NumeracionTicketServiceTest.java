package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.entities.SerieTicket;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.SerieTicketRepository;
import com.costasruben.ovellanegra.tenant.TenantContext;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.security.Sesion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NumeracionTicketServiceTest {

    @Mock private SerieTicketRepository serieRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private RestauranteRepository restaurantes;
    private NumeracionTicketService numeracion;

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
        numeracion = new NumeracionTicketService(serieRepository, ticketRepository, restaurantes);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private void desdeTpv(String serie) {
        Sesion s = new Sesion("Ana", 1L, TipoToken.EMPLEADO, 1L, serie, 2L, "Ana", RolEmpleado.CAMARERO);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(s, null, List.of()));
    }

    private SerieTicket serie(String nombre, long ultimo) {
        SerieTicket s = new SerieTicket(nombre);
        s.setUltimo(ultimo);
        when(serieRepository.findBySerie(nombre)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void asignar_desdeUnTpv_usaSuSerieYElSiguienteNumero() {
        desdeTpv("TPV1");
        SerieTicket s = serie("TPV1", 140);
        Ticket t = new Ticket();

        numeracion.asignar(t, null);

        assertThat(t.getNumeroCompleto()).isEqualTo("TPV1-000141");
        assertThat(s.getUltimo()).isEqualTo(141);
    }

    @Test
    void asignar_sinDispositivo_usaLaSerieWebYLaCreaSiNoExiste() {
        when(serieRepository.findBySerie("WEB")).thenReturn(Optional.empty());
        when(serieRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Ticket t = new Ticket();

        numeracion.asignar(t, null);

        assertThat(t.getSerie()).isEqualTo("WEB");
        assertThat(t.getNumero()).isEqualTo(1);
    }

    @Test
    void asignar_conNumeroDelDispositivoSinConexion_loRespetaYAvanzaLaSerie() {
        desdeTpv("TPV2");
        SerieTicket s = serie("TPV2", 10);
        Ticket t = new Ticket();

        numeracion.asignar(t, 15L);

        assertThat(t.getNumeroCompleto()).isEqualTo("TPV2-000015");
        assertThat(s.getUltimo()).isEqualTo(15);
    }

    @Test
    void asignar_conNumeroYaUsado_devuelve409() {
        desdeTpv("TPV2");
        serie("TPV2", 10);
        when(ticketRepository.existsBySerieAndNumero("TPV2", 7L)).thenReturn(true);
        Ticket t = new Ticket();

        assertThatThrownBy(() -> numeracion.asignar(t, 7L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(t.getNumero()).isNull();
    }

    @Test
    void asignar_ticketYaNumerado_noLoCambia() {
        Ticket t = new Ticket();
        t.setNumero(3L);
        numeracion.asignar(t, null);
        verifyNoInteractions(serieRepository);
    }

    @Test
    void enUnLocalQueComparteNif_todasLasSeriesLlevanSuPrefijo() {
        Restaurante r = new Restaurante("Dos", "dos", "DOS", "h", false);
        ReflectionTestUtils.setField(r, "id", 7L);
        r.numerarAparte();
        when(restaurantes.bloquear(1L)).thenReturn(Optional.of(r));
        for (String s : List.of("L7WEB", "L7TPV1", "L7TPV1F", "L7TPV1R")) serie(s, 0);

        Ticket web = new Ticket(), tpv = new Ticket(), completa = new Ticket(), rectificativa = new Ticket();
        numeracion.asignar(web, null);
        desdeTpv("L7TPV1");
        numeracion.asignar(tpv, 4L); // el que ya imprimió el TPV, tal cual
        numeracion.asignarCompleta(completa, "L7TPV1");
        numeracion.asignarRectificativa(rectificativa, "TPV1"); // la de una factura anterior al prefijo

        assertThat(List.of(web, tpv, completa, rectificativa)).extracting(Ticket::getNumeroCompleto)
                .containsExactly("L7WEB-000001", "L7TPV1-000004", "L7TPV1F-000001", "L7TPV1R-000001");
    }
}
