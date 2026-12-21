package com.costasruben.ovellanegra.verifactu;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class NifTest {

    @ParameterizedTest
    @ValueSource(strings = {"12345678Z", "12345678-z", "X1234567L", "Y1234567X", "B12345674", "Q2826000H", "M1234567L"})
    void validos(String nif) {
        assertThat(Nif.valido(nif)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678A", "X1234567A", "B12345675", "B1234567D", "Q28260008", "1234567Z", "", "ÑÑÑÑÑÑÑÑÑ"})
    void invalidos(String nif) {
        assertThat(Nif.valido(nif)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void normalizar_quitaEspaciosYGuiones() {
        assertThat(Nif.normalizar(" b-1234567 4 ")).isEqualTo("B12345674");
    }
}
