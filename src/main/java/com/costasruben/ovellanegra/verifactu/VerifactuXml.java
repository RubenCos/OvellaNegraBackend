package com.costasruben.ovellanegra.verifactu;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Formato Verifactu según los documentos de la AEAT: huella (especificaciones v0.1.2),
 * registro de alta, sobre SOAP del envío (SuministroLR.xsd) y respuesta (RespuestaSuministro.xsd).
 */
public final class VerifactuXml {

    public static final String NS_LR =
            "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroLR.xsd";
    public static final String NS_SI =
            "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroInformacion.xsd";
    private static final String NS_SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter FECHA_HORA_HUSO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private VerifactuXml() {}

    /** Identificador de una factura: emisor, serie y número, fecha de expedición. */
    public record IdFactura(String nif, String numSerie, LocalDate fecha) {}

    /** Eslabón anterior de la cadena; null en el primer registro. */
    public record Anterior(IdFactura factura, String huella) {}

    public record Sistema(String nombreRazon, String nif, String version, String numeroInstalacion) {}

    /**
     * Datos de un registro de alta con un solo tipo de IVA. En una rectificativa R5 por
     * diferencias los importes van en negativo y {@code rectificada} es la factura original.
     */
    public record Alta(IdFactura factura, String razonEmisor, String tipoFactura, IdFactura rectificada,
                       String descripcion, BigDecimal tipoIva, BigDecimal base, BigDecimal cuota,
                       BigDecimal importeTotal, Anterior anterior, Sistema sistema, String fechaHoraHuso) {}

    public static String fecha(LocalDate fecha) {
        return FECHA.format(fecha);
    }

    public static String fechaHoraHuso(OffsetDateTime instante) {
        return FECHA_HORA_HUSO.format(instante.truncatedTo(ChronoUnit.SECONDS));
    }

    public static String importe(BigDecimal importe) {
        return importe.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** SHA-256 en hexadecimal y mayúsculas de la cadena «campo=valor&...» de un registro de alta. */
    public static String huella(Alta a) {
        return sha256("IDEmisorFactura=" + a.factura().nif().trim()
                + "&NumSerieFactura=" + a.factura().numSerie().trim()
                + "&FechaExpedicionFactura=" + fecha(a.factura().fecha())
                + "&TipoFactura=" + a.tipoFactura()
                + "&CuotaTotal=" + importe(a.cuota())
                + "&ImporteTotal=" + importe(a.importeTotal())
                + "&Huella=" + (a.anterior() == null ? "" : a.anterior().huella())
                + "&FechaHoraHusoGenRegistro=" + a.fechaHoraHuso());
    }

    static String sha256(String cadena) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(cadena.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Elemento RegistroAlta con prefijo sum1 y sin declarar espacios de nombres: lo declara el sobre. */
    public static String registroAlta(Alta a, String huella) {
        return escribir(w -> {
            abrir(w, "RegistroAlta");
            hoja(w, "IDVersion", "1.0");
            abrir(w, "IDFactura");
            hoja(w, "IDEmisorFactura", a.factura().nif());
            hoja(w, "NumSerieFactura", a.factura().numSerie());
            hoja(w, "FechaExpedicionFactura", fecha(a.factura().fecha()));
            w.writeEndElement();
            hoja(w, "NombreRazonEmisor", a.razonEmisor());
            hoja(w, "TipoFactura", a.tipoFactura());
            if (a.rectificada() != null) {
                hoja(w, "TipoRectificativa", "I");
                abrir(w, "FacturasRectificadas");
                abrir(w, "IDFacturaRectificada");
                hoja(w, "IDEmisorFactura", a.rectificada().nif());
                hoja(w, "NumSerieFactura", a.rectificada().numSerie());
                hoja(w, "FechaExpedicionFactura", fecha(a.rectificada().fecha()));
                w.writeEndElement();
                w.writeEndElement();
            }
            hoja(w, "DescripcionOperacion", a.descripcion());
            abrir(w, "Desglose");
            abrir(w, "DetalleDesglose");
            hoja(w, "Impuesto", "01");
            hoja(w, "ClaveRegimen", "01");
            hoja(w, "CalificacionOperacion", "S1");
            hoja(w, "TipoImpositivo", importe(a.tipoIva()));
            hoja(w, "BaseImponibleOimporteNoSujeto", importe(a.base()));
            hoja(w, "CuotaRepercutida", importe(a.cuota()));
            w.writeEndElement();
            w.writeEndElement();
            hoja(w, "CuotaTotal", importe(a.cuota()));
            hoja(w, "ImporteTotal", importe(a.importeTotal()));
            abrir(w, "Encadenamiento");
            if (a.anterior() == null) {
                hoja(w, "PrimerRegistro", "S");
            } else {
                abrir(w, "RegistroAnterior");
                hoja(w, "IDEmisorFactura", a.anterior().factura().nif());
                hoja(w, "NumSerieFactura", a.anterior().factura().numSerie());
                hoja(w, "FechaExpedicionFactura", fecha(a.anterior().factura().fecha()));
                hoja(w, "Huella", a.anterior().huella());
                w.writeEndElement();
            }
            w.writeEndElement();
            abrir(w, "SistemaInformatico");
            hoja(w, "NombreRazon", a.sistema().nombreRazon());
            hoja(w, "NIF", a.sistema().nif());
            hoja(w, "NombreSistemaInformatico", "OvellaNegra TPV");
            hoja(w, "IdSistemaInformatico", "ON");
            hoja(w, "Version", a.sistema().version());
            hoja(w, "NumeroInstalacion", a.sistema().numeroInstalacion());
            hoja(w, "TipoUsoPosibleSoloVerifactu", "S");
            hoja(w, "TipoUsoPosibleMultiOT", "S");
            hoja(w, "IndicadorMultiplesOT", "N");
            w.writeEndElement();
            hoja(w, "FechaHoraHusoGenRegistro", a.fechaHoraHuso());
            hoja(w, "TipoHuella", "01");
            hoja(w, "Huella", huella);
            w.writeEndElement();
        });
    }

    /** Sobre SOAP de RegFactuSistemaFacturacion con hasta 1000 registros de un mismo obligado. */
    public static String sobre(String nifObligado, String razonObligado, List<String> registrosAlta) {
        String cabecera = escribir(w -> {
            w.writeStartElement("sum", "Cabecera", NS_LR);
            abrir(w, "ObligadoEmision");
            hoja(w, "NombreRazon", razonObligado);
            hoja(w, "NIF", nifObligado);
            w.writeEndElement();
            w.writeEndElement();
        });
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .append("<soapenv:Envelope xmlns:soapenv=\"").append(NS_SOAP)
                .append("\" xmlns:sum=\"").append(NS_LR).append("\" xmlns:sum1=\"").append(NS_SI).append("\">")
                .append("<soapenv:Header/><soapenv:Body><sum:RegFactuSistemaFacturacion>").append(cabecera);
        for (String r : registrosAlta) sb.append("<sum:RegistroFactura>").append(r).append("</sum:RegistroFactura>");
        return sb.append("</sum:RegFactuSistemaFacturacion></soapenv:Body></soapenv:Envelope>").toString();
    }

    /** Resultado de un registro en la respuesta: Correcto, AceptadoConErrores o Incorrecto. */
    public record Linea(String numSerie, String estado, String codigoError, String descripcionError,
                        String estadoDuplicado) {}

    /**
     * Respuesta de la AEAT. {@code fault} es el faultcode de un SOAP Fault (sin líneas);
     * si no, {@code estadoEnvio}, el CSV, el tiempo de espera y una línea por registro.
     */
    public record Respuesta(String fault, String faultString, String estadoEnvio, String csv,
                            Integer tiempoEsperaSegundos, List<Linea> lineas) {}

    public static Respuesta leerRespuesta(String xml) {
        Document doc = parsear(xml);
        Element fault = primero(doc.getDocumentElement(), "Fault");
        if (fault != null)
            return new Respuesta(texto(fault, "faultcode"), texto(fault, "faultstring"), null, null, null, List.of());
        String espera = texto(doc.getDocumentElement(), "TiempoEsperaEnvio");
        List<Linea> lineas = new ArrayList<>();
        NodeList nodos = doc.getElementsByTagNameNS("*", "RespuestaLinea");
        for (int i = 0; i < nodos.getLength(); i++) {
            Element l = (Element) nodos.item(i);
            Element duplicado = primero(l, "RegistroDuplicado");
            lineas.add(new Linea(texto(l, "NumSerieFactura"), texto(l, "EstadoRegistro"),
                    texto(l, "CodigoErrorRegistro"), texto(l, "DescripcionErrorRegistro"),
                    duplicado == null ? null : texto(duplicado, "EstadoRegistroDuplicado")));
        }
        return new Respuesta(null, null, texto(doc.getDocumentElement(), "EstadoEnvio"),
                texto(doc.getDocumentElement(), "CSV"),
                espera == null || espera.isBlank() ? null : Integer.valueOf(espera.trim()), lineas);
    }

    private static Document parsear(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalArgumentException("Respuesta de la AEAT ilegible: " + e.getMessage(), e);
        }
    }

    private static Element primero(Element padre, String nombre) {
        NodeList n = padre.getElementsByTagNameNS("*", nombre);
        if (n.getLength() == 0) n = padre.getElementsByTagName(nombre); // faultcode y faultstring van sin espacio de nombres
        return n.getLength() == 0 ? null : (Element) n.item(0);
    }

    private static String texto(Element padre, String nombre) {
        Element e = primero(padre, nombre);
        return e == null ? null : e.getTextContent().trim();
    }

    private interface Escritura {
        void en(XMLStreamWriter w) throws XMLStreamException;
    }

    private static String escribir(Escritura escritura) {
        try {
            StringWriter out = new StringWriter();
            XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out);
            escritura.en(w);
            w.close();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void abrir(XMLStreamWriter w, String nombre) throws XMLStreamException {
        w.writeStartElement("sum1", nombre, NS_SI);
    }

    private static void hoja(XMLStreamWriter w, String nombre, String valor) throws XMLStreamException {
        abrir(w, nombre);
        w.writeCharacters(valor == null ? "" : valor);
        w.writeEndElement();
    }
}
