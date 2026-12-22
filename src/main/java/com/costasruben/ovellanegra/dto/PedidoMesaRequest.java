package com.costasruben.ovellanegra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Lo que manda el móvil del cliente. Sin mesa ni precios: la mesa es la del código y el precio, el de la carta. */
public record PedidoMesaRequest(
        @NotEmpty(message = "el pedido está vacío") @Size(max = 30) List<CrearComandaRequest.@Valid LineaRequest> lineas) {}
