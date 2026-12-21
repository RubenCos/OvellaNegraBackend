package com.costasruben.ovellanegra.enums;

/** Con qué se identifica al cliente de una factura completa, y su código en la AEAT (lista L7 de Verifactu). */
public enum TipoIdentificacion {
    /** NIF español. Va en su propio campo, sin código. */
    NIF(null),
    /** NIF-IVA de otro país de la UE, con su prefijo: PT123456789. */
    NIF_IVA("02"),
    PASAPORTE("03"),
    /** Documento oficial del país de residencia. */
    DOCUMENTO("04"),
    /** NIF español correcto que la AEAT no tiene en su censo. */
    NO_CENSADO("07");

    private final String codigoAeat;

    TipoIdentificacion(String codigoAeat) {
        this.codigoAeat = codigoAeat;
    }

    public String getCodigoAeat() { return codigoAeat; }
}
