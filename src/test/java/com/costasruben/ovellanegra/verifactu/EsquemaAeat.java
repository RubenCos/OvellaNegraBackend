package com.costasruben.ovellanegra.verifactu;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Valida el cuerpo de un envío contra los XSD oficiales de la AEAT (src/test/resources/verifactu). */
final class EsquemaAeat {

    private static final Schema ESQUEMA;

    static {
        try {
            SchemaFactory f = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            ESQUEMA = f.newSchema(EsquemaAeat.class.getResource("/verifactu/SuministroLR.xsd"));
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private EsquemaAeat() {}

    /** Lanza una excepción con el motivo si el RegFactuSistemaFacturacion del sobre no cumple el XSD. */
    static void validarSobre(String sobre) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(sobre.getBytes(StandardCharsets.UTF_8)));
        Node cuerpo = doc.getElementsByTagNameNS(VerifactuXml.NS_LR, "RegFactuSistemaFacturacion").item(0);
        if (cuerpo == null) throw new IllegalArgumentException("El sobre no lleva RegFactuSistemaFacturacion");
        ESQUEMA.newValidator().validate(new DOMSource(cuerpo));
    }
}
