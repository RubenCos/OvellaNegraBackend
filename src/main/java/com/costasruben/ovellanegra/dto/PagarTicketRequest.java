package com.costasruben.ovellanegra.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PagarTicketRequest {

    @NotNull
    private Integer mesaNumero;

    @NotBlank
    private String metodoPago;

    @NotNull
    @DecimalMin(value = "0.01", inclusive = true)
    private BigDecimal importe;

    @JsonAlias({ "pagoTotal", "pagototal" })
    private Boolean pagoTotal;

    /**
     * Desglose opcional de qué líneas/cantidades cubre este cobro. Sin esto
     * solo se conoce el importe agregado y no hay forma de saber, al
     * reabrir el modal de cobro, qué platos concretos ya se pagaron.
     */
    @Valid
    private List<LineaPagoRequest> lineas;

    /**
     * Número que el dispositivo propone en su serie (el TPV lo manda siempre, con o sin
     * conexión). Si ya existe, 409. Si no viene, lo asigna el servidor.
     */
    @Min(1)
    private Long numeroTicket;

    /**
     * Solo para cobros hechos sin conexión desde un dispositivo: cuándo se cobró. Se imprime
     * en el recibo; la caja sigue contando el pago por la hora en que llegó.
     */
    private LocalDateTime fechaHoraCliente;

    /**
     * En el cobro que liquida la cuenta: lo que falta por salir sigue en cocina hasta que se recoja, con la mesa ya libre.
     * Sin decir nada se da por servido. En la barra es siempre así.
     */
    private Boolean sigueEnCocina;

    /**
     * Datos del cliente para una factura completa en vez de la simplificada. Solo en el cobro que
     * liquida la cuenta; la numera el servidor, así que {@code numeroTicket} no se usa.
     */
    @Valid
    private ClienteDto cliente;

    public boolean isPagoTotal() {
        return Boolean.TRUE.equals(pagoTotal);
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineaPagoRequest {
        @NotNull
        private Long lineaId;

        @NotNull
        @Min(1)
        private Integer cantidad;
    }
}