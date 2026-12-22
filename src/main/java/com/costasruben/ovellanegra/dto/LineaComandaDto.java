package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.Curso;
import com.costasruben.ovellanegra.enums.EstadoLinea;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.enums.TamanoRacion;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class LineaComandaDto {
    private Long id;
    private Long platoId;
    private String platoNombre;
    private Integer cantidad;
    private TamanoRacion tamano;
    private BigDecimal precioUnitario; // lo que se cobra, IVA incluido y con el descuento aplicado
    private BigDecimal precioCarta;    // antes del descuento; null si no lo tiene
    private BigDecimal descuentoPorc;  // 100 = invitación
    private String motivoDescuento;
    private String observaciones;
    private EstadoLinea estado;
    private Responsable responsable;   // COCINA o BARRA
    private Integer cantidadCobrada;   // unidades ya pagadas (solo en el contexto de un ticket)
    private LocalDateTime fechaHora;   // alta de la línea; permite resaltar en cocina las añadidas en un "sigue"
    private Boolean entregada;         // entrega independiente por responsable (cocina/barra)
    private Curso curso;               // 1º, 2º o postre; null en barra
    private Boolean retenida;          // en espera hasta que la sala marche su curso
    private LocalDateTime horaMarcha;  // cuándo llegó a cocina; agrupa los tickets y arranca su temporizador
}
