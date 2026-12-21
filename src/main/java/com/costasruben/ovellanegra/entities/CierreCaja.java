package com.costasruben.ovellanegra.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cierre de caja (Z): reconciliación del efectivo físico contra lo calculado a
 * partir de los pagos y movimientos del periodo [fechaInicio, fechaFin]. Tarjeta y Bizum
 * liquidan electrónicamente y no requieren conteo, por eso solo el efectivo
 * tiene descuadre. Es inmutable: una vez guardado no cambia aunque lleguen cobros después.
 */
@Entity
@Immutable
@Table(name = "cierres_caja",
        uniqueConstraints = @UniqueConstraint(name = "uk_cierre_numero", columnNames = {"restaurante_id", "numero"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CierreCaja {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    /** Número de Z, correlativo por restaurante. */
    private Long numero;

    @Column(nullable = false)
    private LocalDateTime fechaInicio;

    @Column(nullable = false)
    private LocalDateTime fechaFin;

    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalEfectivo = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalTarjeta = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalBizum = BigDecimal.ZERO;

    /** Cajón de seguridad: metodoPago en Pago es un String libre, no un enum. */
    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalOtros = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalGeneral = BigDecimal.ZERO;

    @Column(nullable = false)
    @Builder.Default
    private Integer numPagos = 0;

    /** Fondo de cambio en caja, introducido por quien cierra; se resta de efectivoContado antes de calcular descuadre. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal fondoCaja;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal efectivoContado;

    @Column(nullable = false, precision = 10, scale = 2, columnDefinition = "decimal(10,2) default 0")
    @Builder.Default
    private BigDecimal entradas = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2, columnDefinition = "decimal(10,2) default 0")
    @Builder.Default
    private BigDecimal salidas = BigDecimal.ZERO;

    /** fondoCaja + totalEfectivo + entradas − salidas: lo que debería haber en el cajón. */
    @Column(precision = 10, scale = 2)
    private BigDecimal efectivoEsperado;

    /** efectivoContado − efectivoEsperado: positivo = sobra, negativo = falta. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal descuadre;

    @Column(length = 100)
    private String responsable;

    @Column(length = 500)
    private String notas;

    /** Mesas que seguían abiertas al cerrar; si había alguna, quién confirmó el cierre. */
    @Column(columnDefinition = "int default 0")
    @Builder.Default
    private Integer mesasAbiertas = 0;

    @Column(length = 100)
    private String forzadoPor;

    /** Instantánea JSON del informe del periodo y del recuento: el Z se reimprime tal cual se cerró. */
    @Lob
    @Column(columnDefinition = "LONGTEXT")
    private String instantanea;
}
