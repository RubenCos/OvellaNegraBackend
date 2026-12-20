package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.TamanoRacion;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class CrearComandaRequest {

    @NotNull
    private Long mesaId;

    private String notas;

    @NotNull
    private List<LineaRequest> lineas;

    /**
     * La comanda se tomó sin conexión y se envía al recuperarla: la comida ya
     * salió, así que no se recorta ni se rechaza por falta de raciones.
     */
    private Boolean creadaSinConexion;

    /** Hora en que se tomó en el dispositivo (solo se usa con creadaSinConexion). */
    private LocalDateTime fechaHoraCliente;

    @Data
    public static class LineaRequest {
        @NotNull
        private Long platoId;

        @NotNull
        @Min(1)
        private Integer cantidad;

        /** Null se trata como ENTERA. */
        private TamanoRacion tamano;

        private String observaciones;
    }
}
