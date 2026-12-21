package com.costasruben.ovellanegra.verifactu;

import java.util.Locale;

/** NIF español: DNI, NIE, NIF especial (K, L, M) o CIF, con su letra o dígito de control. */
public final class Nif {

    private static final String LETRAS_DNI = "TRWAGMYFPDXBNJZSQVHLCKE";
    private static final String LETRAS_CIF = "JABCDEFGHI";

    private Nif() {}

    /** Mayúsculas y sin espacios ni guiones: «12345678-z» pasa a «12345678Z». */
    public static String normalizar(String nif) {
        return nif == null ? null : nif.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    public static boolean valido(String nif) {
        String n = normalizar(nif);
        if (n == null || !n.matches("[0-9A-Z]{9}")) return false;
        char primero = n.charAt(0), control = n.charAt(8);
        if (n.matches("\\d{8}[A-Z]")) return letraDni(Long.parseLong(n.substring(0, 8))) == control;
        if (n.matches("[XYZ]\\d{7}[A-Z]"))
            return letraDni(Long.parseLong("XYZ".indexOf(primero) + n.substring(1, 8))) == control;
        if (n.matches("[KLM]\\d{7}[A-Z]")) return letraDni(Long.parseLong(n.substring(1, 8))) == control;
        if (n.matches("[ABCDEFGHJNPQRSUVW]\\d{7}[0-9A-J]")) return controlCif(n);
        return false;
    }

    private static char letraDni(long numero) {
        return LETRAS_DNI.charAt((int) (numero % 23));
    }

    private static boolean controlCif(String n) {
        int suma = 0;
        for (int i = 1; i <= 7; i++) {
            int d = n.charAt(i) - '0';
            if (i % 2 == 1) { d *= 2; d = d / 10 + d % 10; }
            suma += d;
        }
        int digito = (10 - suma % 10) % 10;
        char control = n.charAt(8), tipo = n.charAt(0);
        boolean soloLetra = "NPQRSW".indexOf(tipo) >= 0, soloDigito = "ABEH".indexOf(tipo) >= 0;
        boolean esDigito = Character.isDigit(control);
        if (esDigito) return !soloLetra && control - '0' == digito;
        return !soloDigito && control == LETRAS_CIF.charAt(digito);
    }
}
