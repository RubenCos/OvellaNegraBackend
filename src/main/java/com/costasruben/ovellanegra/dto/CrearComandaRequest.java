package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.Curso;
import com.costasruben.ovellanegra.enums.ParteMenu;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Data
public class CrearComandaRequest {

    @NotNull
    private Long mesaId;

    private String notas;

    @NotNull
    @Valid
    private List<LineaRequest> lineas;

    /**
     * La comanda se tomó sin conexión y se envía al recuperarla: la comida ya
     * salió, así que no se recorta ni se rechaza por falta de raciones.
     */
    private Boolean creadaSinConexion;

    /**
     * Todo sale a cocina ya. Si no, solo sale el primer curso de cocina del envío y el resto
     * espera a que la sala lo marche.
     */
    private Boolean marcharTodo;

    /** Hora en que se tomó en el dispositivo (solo se usa con creadaSinConexion). */
    private LocalDateTime fechaHoraCliente;

    /**
     * Los cursos que seguían en espera en el TPV cuando se tomó (solo con creadaSinConexion): lo demás ya ha salido
     * a cocina y no hay nada que decidir aquí.
     */
    private Set<Curso> cursosEnEspera;

    @Data
    public static class LineaRequest {
        /** La pone el TPV, única: con ella se sigue la línea aunque aún no haya llegado al servidor. */
        @Size(max = 40)
        private String clave;

        @NotNull
        private Long platoId;

        @NotNull
        @Min(1)
        private Integer cantidad;

        /** Null se trata como ENTERA. */
        private TamanoRacion tamano;

        @Size(max = 200)
        private String observaciones;

        /** Null: según la categoría del plato. Se ignora en lo que prepara la barra. */
        private Curso curso;

        /** Extras elegidos (ids de opción). Su suplemento lo suma el servidor. */
        @Size(max = 50)
        private List<Long> opcionIds;

        /** Alergias de quien lo va a comer: cocina las ve destacadas. */
        private Set<Alergeno> alergias;

        /** Si el plato es un menú del día, qué se ha elegido de cada parte. */
        @Valid
        @Size(max = 10)
        private List<EleccionMenu> menu;
    }

    @Data
    public static class EleccionMenu {
        @NotNull
        private ParteMenu parte;

        @NotNull
        private Long platoId;

        @Size(max = 50)
        private List<Long> opcionIds;
        private Set<Alergeno> alergias;

        @Size(max = 200)
        private String observaciones;
    }
}
