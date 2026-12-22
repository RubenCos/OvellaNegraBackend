package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.FormaMesa;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import lombok.*;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "mesas", uniqueConstraints = @UniqueConstraint(columnNames = {"restaurante_id", "numero"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Mesa {

    /**
     * Las mesas desde este número no están en el plano: son la «Barra» de cada TPV, para la venta rápida.
     * Se cobran, facturan y funcionan sin conexión como cualquier otra.
     */
    public static final int PRIMERA_BARRA = 9000;

    private static final SecureRandom AZAR = new SecureRandom();
    /** Sin letras ni cifras que se confundan al dictarlas (0/o, 1/l/i). */
    private static final String ALFABETO = "23456789abcdefghjkmnpqrstuvwxyz";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Restaurante dueño de la fila: Hibernate lo rellena y filtra solo (multi-tenant por discriminador). */
    @TenantId
    @Column(name = "restaurante_id", nullable = false, updatable = false)
    private Long restauranteId;

    @Column(nullable = false)
    private Integer numero;

    @Column(nullable = false)
    private Integer capacidad;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private EstadoMesa estado = EstadoMesa.LIBRE;

    /** Posición manual en el mapa de Cobros (% del lienzo, 0-100). Null hasta que se arrastra por primera vez. */
    private Double posX;
    private Double posY;

    /** Zona del plano (salón, terraza...). Null en mesas creadas antes de existir las zonas. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "zona_id")
    private Zona zona;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20) default 'RECTANGULAR'")
    @Builder.Default
    private FormaMesa forma = FormaMesa.RECTANGULAR;

    /** Girada 90° en el plano (mesas alargadas en vertical). */
    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private Boolean girada = false;

    /** Lo que identifica a la mesa en su QR: al azar, para que nadie pida desde casa cambiando un número en la dirección. */
    @Column(length = 20)
    private String codigoQr;

    @OneToMany(mappedBy = "mesa", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Comanda> comandas = new ArrayList<>();

    public boolean esBarra() {
        return numero != null && numero >= PRIMERA_BARRA;
    }

    /** Un código nuevo deja sin valor el QR impreso hasta ahora. */
    public void renovarCodigoQr() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) s.append(ALFABETO.charAt(AZAR.nextInt(ALFABETO.length())));
        codigoQr = s.toString();
    }

    @PrePersist
    private void prePersist() {
        if (codigoQr == null) renovarCodigoQr();
    }
}
