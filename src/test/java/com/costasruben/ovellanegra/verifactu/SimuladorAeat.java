package com.costasruben.ovellanegra.verifactu;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio VerifactuSOAP de pruebas: valida cada envío contra los XSD oficiales y responde con el
 * formato de RespuestaSuministro.xsd. Un envío que no cumple el esquema recibe un SOAP Fault 4102.
 * Recuerda las facturas que ha aceptado y aplica las operativas de alta y anulación del documento de
 * validaciones (v1.2.2, anexo 6): qué combinaciones de Subsanacion, RechazoPrevio y SinRegistroPrevio valen.
 */
final class SimuladorAeat implements AutoCloseable {

    private static final Pattern REGISTRO = Pattern.compile("<sum:RegistroFactura>(.*?)</sum:RegistroFactura>", Pattern.DOTALL);

    private final HttpServer server;
    final List<String> recibidos = new CopyOnWriteArrayList<>();
    /** Lo que la AEAT tiene de cada factura: Correcta o Anulada. */
    final Map<String, String> facturas = new ConcurrentHashMap<>();
    volatile Set<String> incorrectos = Set.of();
    /** NIF de clientes que no están en el censo. */
    volatile Set<String> noCensados = Set.of();
    volatile boolean caido;
    volatile int tiempoEspera = 60;

    SimuladorAeat() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP", this::atender);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP";
    }

    private void atender(HttpExchange ex) throws IOException {
        String sobre = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        recibidos.add(sobre);
        if (caido) {
            ex.sendResponseHeaders(503, -1);
            ex.close();
            return;
        }
        String respuesta;
        int estado = 200;
        try {
            EsquemaAeat.validarSobre(sobre);
            respuesta = respuesta(sobre);
        } catch (Exception e) {
            estado = 500;
            respuesta = "<env:Envelope xmlns:env=\"http://schemas.xmlsoap.org/soap/envelope/\"><env:Body><env:Fault>"
                    + "<faultcode>env:Client</faultcode><faultstring>Codigo[4102].El XML no cumple el esquema. "
                    + escapar(e.getMessage()) + "</faultstring></env:Fault></env:Body></env:Envelope>";
        }
        byte[] cuerpo = respuesta.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/xml; charset=UTF-8");
        ex.sendResponseHeaders(estado, cuerpo.length);
        ex.getResponseBody().write(cuerpo);
        ex.close();
    }

    private record Error(String codigo, String descripcion, String duplicado) {
        Error(String codigo, String descripcion) { this(codigo, descripcion, null); }
    }

    private static String valor(String registro, String campo) {
        Matcher m = Pattern.compile("<sum1:" + campo + ">(.*?)</sum1:" + campo + ">", Pattern.DOTALL).matcher(registro);
        return m.find() ? m.group(1) : null;
    }

    /** Null si el registro se acepta. */
    private Error comprobar(String registro, String serie, boolean anulacion) {
        String tiene = facturas.get(serie), rechazoPrevio = valor(registro, "RechazoPrevio");
        if (incorrectos.contains(serie)) return new Error("1100", "Valor o tipo incorrecto");
        Error duplicado = new Error("3000", "Registro de facturación duplicado", tiene);
        Error noExiste = new Error("3002", "No existe el registro de facturación");
        if (anulacion) {
            boolean sinRegistro = "S".equals(valor(registro, "SinRegistroPrevio"));
            return sinRegistro ? (tiene == null ? null : duplicado) : (tiene == null ? noExiste : null);
        }
        boolean subsanacion = "S".equals(valor(registro, "Subsanacion"));
        if (!subsanacion && rechazoPrevio != null) return new Error("1161", "RechazoPrevio sin Subsanacion");
        boolean nueva = !subsanacion || "X".equals(rechazoPrevio);
        if (nueva && tiene != null) return duplicado;
        if (!nueva && tiene == null) return noExiste;
        String tipo = valor(registro, "TipoFactura"), destinatario = valor(registro, "Destinatarios");
        boolean simplificada = tipo.equals("F2") || tipo.equals("R5");
        if (simplificada && destinatario != null) return new Error("1190", "Destinatarios no puede ir en F2 ni R5");
        if (!simplificada && destinatario == null) return new Error("1189", "Destinatarios es obligatorio");
        if (tipo.equals("F2") && Double.parseDouble(valor(registro, "ImporteTotal")) > 3010) return new Error("1150", "Simplificada de más de 3.000");
        if (destinatario != null && noCensados.contains(String.valueOf(valor(destinatario, "NIF"))))
            return new Error("1193", "El NIF del destinatario no está en el censo");
        return null;
    }

    private String respuesta(String sobre) {
        StringBuilder lineas = new StringBuilder();
        int malos = 0, total = 0;
        Matcher m = REGISTRO.matcher(sobre);
        while (m.find()) {
            total++;
            String registro = m.group(1);
            boolean anulacion = registro.startsWith("<sum1:RegistroAnulacion>");
            String serie = valor(registro, anulacion ? "NumSerieFacturaAnulada" : "NumSerieFactura");
            Error error = comprobar(registro, serie, anulacion);
            if (error == null) facturas.put(serie, anulacion ? "Anulada" : "Correcta"); else malos++;
            lineas.append("<tikR:RespuestaLinea><tikR:IDFactura><tik:NumSerieFactura>").append(serie)
                    .append("</tik:NumSerieFactura></tikR:IDFactura><tikR:Operacion><tik:TipoOperacion>")
                    .append(anulacion ? "Anulacion" : "Alta").append("</tik:TipoOperacion></tikR:Operacion><tikR:EstadoRegistro>")
                    .append(error == null ? "Correcto</tikR:EstadoRegistro>"
                            : "Incorrecto</tikR:EstadoRegistro><tikR:CodigoErrorRegistro>" + error.codigo + "</tikR:CodigoErrorRegistro>"
                            + "<tikR:DescripcionErrorRegistro>" + error.descripcion + "</tikR:DescripcionErrorRegistro>"
                            + (error.duplicado == null ? "" : "<tikR:RegistroDuplicado><tik:EstadoRegistroDuplicado>" + error.duplicado
                            + "</tik:EstadoRegistroDuplicado></tikR:RegistroDuplicado>"))
                    .append("</tikR:RespuestaLinea>");
        }
        String estado = malos == 0 ? "Correcto" : malos == total ? "Incorrecto" : "ParcialmenteCorrecto";
        return "<env:Envelope xmlns:env=\"http://schemas.xmlsoap.org/soap/envelope/\"><env:Body>"
                + "<tikR:RespuestaRegFactuSistemaFacturacion xmlns:tikR=\"https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/RespuestaSuministro.xsd\""
                + " xmlns:tik=\"" + VerifactuXml.NS_SI + "\">"
                + (malos == total ? "" : "<tikR:CSV>SIM" + recibidos.size() + "</tikR:CSV>")
                + "<tikR:TiempoEsperaEnvio>" + tiempoEspera + "</tikR:TiempoEsperaEnvio>"
                + "<tikR:EstadoEnvio>" + estado + "</tikR:EstadoEnvio>" + lineas
                + "</tikR:RespuestaRegFactuSistemaFacturacion></env:Body></env:Envelope>";
    }

    private static String escapar(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
