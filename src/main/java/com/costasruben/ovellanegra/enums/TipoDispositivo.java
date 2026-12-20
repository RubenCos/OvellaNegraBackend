package com.costasruben.ovellanegra.enums;

/** El prefijo da nombre a la serie de tickets del dispositivo (TPV1, COC1, BAR1). */
public enum TipoDispositivo {
    TPV("TPV"), COCINA("COC"), BARRA("BAR");

    private final String prefijoSerie;

    TipoDispositivo(String prefijoSerie) { this.prefijoSerie = prefijoSerie; }

    public String getPrefijoSerie() { return prefijoSerie; }
}
