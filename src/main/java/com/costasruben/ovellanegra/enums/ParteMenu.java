package com.costasruben.ovellanegra.enums;

/** Cada elección de un menú del día: como mucho un plato de cada parte. */
public enum ParteMenu {
    PRIMERO, SEGUNDO, POSTRE, BEBIDA;

    /** El curso en el que sale de cocina; la bebida no espera. */
    public Curso curso() {
        return this == BEBIDA ? null : Curso.valueOf(name());
    }
}
