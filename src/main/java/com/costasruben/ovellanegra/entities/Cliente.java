package com.costasruben.ovellanegra.entities;

import com.costasruben.ovellanegra.enums.TipoIdentificacion;
import jakarta.persistence.*;

/**
 * Destinatario de una factura completa. Es una copia dentro de la factura: si el cliente
 * cambia de domicilio, las ya emitidas no cambian.
 */
@Embeddable
public class Cliente {

    @Enumerated(EnumType.STRING)
    @Column(name = "cliente_tipo_id", length = 20)
    private TipoIdentificacion tipoId;

    @Column(name = "cliente_identificacion", length = 20)
    private String identificacion;

    /** Código ISO de dos letras; ES con un NIF español. */
    @Column(name = "cliente_pais", length = 2)
    private String pais;

    @Column(name = "cliente_nombre", length = 120)
    private String nombre;

    @Column(name = "cliente_domicilio", length = 200)
    private String domicilio;

    protected Cliente() {}

    public Cliente(TipoIdentificacion tipoId, String identificacion, String pais, String nombre, String domicilio) {
        this.tipoId = tipoId;
        this.identificacion = identificacion;
        this.pais = pais;
        this.nombre = nombre;
        this.domicilio = domicilio;
    }

    /** El mismo cliente, identificado ante la AEAT como «no censado». */
    public Cliente noCensado() {
        return new Cliente(TipoIdentificacion.NO_CENSADO, identificacion, pais, nombre, domicilio);
    }

    public TipoIdentificacion getTipoId() { return tipoId; }
    public String getIdentificacion() { return identificacion; }
    public String getPais() { return pais; }
    public String getNombre() { return nombre; }
    public String getDomicilio() { return domicilio; }
}
