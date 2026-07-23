package com.costasruben.ovellanegra.service.impl;

import com.costasruben.ovellanegra.dto.CerrarCajaRequest;
import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Pago;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.repository.CierreCajaRepository;
import com.costasruben.ovellanegra.repository.PagoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CajaServiceImplTest {

    @Mock private PagoRepository pagoRepository;
    @Mock private CierreCajaRepository cierreCajaRepository;

    @InjectMocks
    private CajaServiceImpl cajaService;

    private Pago pagoEfectivo(String importe) {
        Mesa mesa = Mesa.builder().id(1L).numero(5).capacidad(4).build();
        Ticket ticket = Ticket.builder().id(10L).mesa(mesa).build();
        return Pago.builder().id(100L).ticket(ticket).importe(new BigDecimal(importe))
                .metodoPago("EFECTIVO").fecha(LocalDateTime.now()).build();
    }

    private CerrarCajaRequest cerrarCajaRequest(String efectivoContado, String fondoCaja) {
        return new CerrarCajaRequest(new BigDecimal(efectivoContado), new BigDecimal(fondoCaja), "Ana", null);
    }

    @Test
    void cerrarCaja_restaFondoCajaDelDescuadre() {
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.empty());
        when(pagoRepository.findByFechaBetweenConTicketYMesa(any(), any())).thenReturn(List.of(pagoEfectivo("8.80")));
        when(cierreCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CierreCajaDto dto = cajaService.cerrarCaja(cerrarCajaRequest("150.00", "50.00"));

        assertThat(dto.getFondoCaja()).isEqualByComparingTo("50.00");
        assertThat(dto.getDescuadre()).isEqualByComparingTo("91.20");
    }

    @Test
    void cerrarCaja_fondoCajaMayorQueSobrante_descuadreNegativoAunqueEfectivoContadoAumente() {
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.empty());
        when(pagoRepository.findByFechaBetweenConTicketYMesa(any(), any())).thenReturn(List.of(pagoEfectivo("8.80")));
        when(cierreCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // efectivoContado (45.00) > ventas en efectivo (8.80), pero el fondo de caja (50.00)
        // es mayor que ese sobrante aparente: el descuadre real debe salir negativo.
        CierreCajaDto dto = cajaService.cerrarCaja(cerrarCajaRequest("45.00", "50.00"));

        assertThat(dto.getDescuadre()).isEqualByComparingTo("-13.80");
    }

    @Test
    void cerrarCaja_fondoCajaCero_secomportaComoDiferenciaSimple() {
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.empty());
        when(pagoRepository.findByFechaBetweenConTicketYMesa(any(), any())).thenReturn(List.of(pagoEfectivo("8.80")));
        when(cierreCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CierreCajaDto dto = cajaService.cerrarCaja(cerrarCajaRequest("150.00", "0.00"));

        assertThat(dto.getDescuadre()).isEqualByComparingTo("141.20");
    }

    @Test
    void cerrarCaja_persisteFondoCajaEnElCierre() {
        when(cierreCajaRepository.findTopByOrderByFechaFinDesc()).thenReturn(Optional.empty());
        when(pagoRepository.findByFechaBetweenConTicketYMesa(any(), any())).thenReturn(List.of(pagoEfectivo("8.80")));
        when(cierreCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        cajaService.cerrarCaja(cerrarCajaRequest("150.00", "50.00"));

        verify(cierreCajaRepository).save(argThat(c -> c.getFondoCaja().compareTo(new BigDecimal("50.00")) == 0));
    }
}
