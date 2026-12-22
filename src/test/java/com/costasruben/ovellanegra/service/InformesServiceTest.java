package com.costasruben.ovellanegra.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InformesServiceTest {

    @Test
    void celda_escapaLoQueRompeElCsv_yLoQueExcelEjecutaria() {
        assertThat(InformesService.celda("Bar O Fogón")).isEqualTo("Bar O Fogón");
        assertThat(InformesService.celda(null)).isEmpty();
        assertThat(InformesService.celda("A;B")).isEqualTo("\"A;B\"");
        assertThat(InformesService.celda("El \"Pepe\"")).isEqualTo("\"El \"\"Pepe\"\"\"");
        assertThat(InformesService.celda("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        for (String malo : new String[]{"+34 600", "@suma", "-cmd", "\t=1"}) assertThat(InformesService.celda(malo)).startsWith("'");
        // Un importe negativo sigue siendo un número.
        assertThat(InformesService.celda("-11,00")).isEqualTo("-11,00");
    }
}
