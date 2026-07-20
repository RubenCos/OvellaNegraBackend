package com.costasruben.ovellanegra.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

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

    public boolean isPagoTotal() {
        return Boolean.TRUE.equals(pagoTotal);
    }
}