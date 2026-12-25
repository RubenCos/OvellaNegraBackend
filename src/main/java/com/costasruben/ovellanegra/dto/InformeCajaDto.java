package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Informe de caja de un periodo. Es el informe X mientras el periodo está abierto
 * (GET /api/caja/hoy) y queda congelado dentro del Z al cerrar.
 * Con arqueo ciego, quien no es ADMIN lo recibe sin las cifras que delatan el efectivo (van a null).
 */
@Data
public class InformeCajaDto {
    /** Quién emite el informe. Queda congelado con el Z, aunque luego cambie. */
    private String restaurante;
    private String razonSocial;
    private String nif;

    private LocalDateTime desde;
    private LocalDateTime hasta;
    private List<PagoLogDto> pagos;
    private BigDecimal totalEfectivo;
    private BigDecimal totalTarjeta;
    private BigDecimal totalBizum;
    private BigDecimal totalOtros;
    private BigDecimal totalGeneral;
    private Integer numPagos;

    /** Movimientos de efectivo que no son cobros, y su suma por tipo. */
    private List<MovimientoCajaDto> movimientos;
    private BigDecimal entradas;
    private BigDecimal salidas;
    /** Efectivo que debería haber además del fondo: cobros en efectivo + entradas − salidas. */
    private BigDecimal efectivoNeto;

    /** Lo que se ha dejado de cobrar en el periodo por descuentos e invitaciones. */
    private BigDecimal descuentos;

    private List<IvaDto> ivas;
    private List<VentasEmpleadoDto> porEmpleado;
    private List<MesaAbiertaDto> mesasAbiertas;
    /** Solo en la caja abierta: otros TPV sin conexión, que pueden tener cobros sin subir. */
    private List<DispositivoCaidoDto> sinConexion;
    /** Número que llevará el Z al cerrar este periodo. */
    private Long proximoZ;
    /** True si el informe va recortado por arqueo ciego. */
    private boolean ciego;
}
