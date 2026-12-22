package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.Curso;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Data
public class LineaComandaDto {
    private Long id;
    private String clave;              // la que le puso el TPV al apuntarla; null si no se la puso
    private Long platoId;
    private String platoNombre;
    private Integer cantidad;
    private TamanoRacion tamano;
    private BigDecimal precioUnitario; // lo que se cobra, IVA incluido y con el descuento aplicado
    private BigDecimal precioCarta;    // antes del descuento; null si no lo tiene
    private BigDecimal descuentoPorc;  // 100 = invitación
    private String motivoDescuento;
    private String observaciones;
    private List<String> detalle;      // extras elegidos o, en un menú, sus platos
    private Set<Alergeno> alergias;    // de quien lo va a comer
    private String menuGrupo;          // une un menú con sus platos
    private boolean deMenu;            // plato dentro de un menú: va a cocina, no se cobra suelto
    private EstadoLinea estado;
    private Responsable responsable;   // COCINA o BARRA
    private Integer cantidadCobrada;   // unidades ya pagadas (solo en el contexto de un ticket)
    private LocalDateTime fechaHora;   // alta de la línea; permite resaltar en cocina las añadidas en un "sigue"
    private Boolean entregada;         // entrega independiente por responsable (cocina/barra)
    private Curso curso;               // 1º, 2º o postre; null en barra
    private Boolean retenida;          // en espera hasta que la sala marche su curso
    private LocalDateTime horaMarcha;  // cuándo llegó a cocina; agrupa los tickets y arranca su temporizador
}
