package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.EstiloPlatos;
import com.costasruben.ovellanegra.enums.LetraCarta;
import com.costasruben.ovellanegra.enums.TemaCarta;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Lo que el dueño ha elegido para su carta, sus carteles y su ticket. Vacío significa «lo del tema». */
@Embeddable
public record Diseno(
        @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(length = 20) TemaCarta tema,
        @Column(length = 7) String colorFondo,
        @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(length = 20) LetraCarta letra,
        @Column(length = 300) String portadaUrl,
        @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(length = 20) EstiloPlatos estiloPlatos,
        @Column(length = 160) String bienvenida,
        @Column(length = 20) String telefono,
        @Column(length = 100) String web,
        @Column(length = 30) String instagram,
        @Column(length = 80) String textoCartel,
        @Column(length = 200) String pieTicket) {

    /** El de quien no ha elegido nada. */
    public static final Diseno INICIAL =
            new Diseno(TemaCarta.CLASICO, null, null, null, EstiloPlatos.LISTA, null, null, null, null, null, null);

    /** Los colores, la letra, la portada y los platos de otro; los textos y el contacto siguen siendo de este. */
    public Diseno conAspectoDe(Diseno o) {
        return new Diseno(o.tema, o.colorFondo, o.letra, o.portadaUrl, o.estiloPlatos, bienvenida, telefono, web, instagram, textoCartel, pieTicket);
    }
}
