package at.ac.fhtw.swen3.paperless.batchworker;

import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
class AccessLogXmlReader {

    List<AccessEvent> readEvents(Path file) throws IOException, SAXException, ParserConfigurationException {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

        //access logs dont need a DOCTYPE, so we are rejecting it (to prevent external entity resolution)
        //why its important: source: https://docs.oracle.com/en/java/javase/11/security/java-api-xml-processing-jaxp-security-guide.html
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var parser = factory.newDocumentBuilder();
        parser.setErrorHandler(new DefaultHandler());
        Element root = parser.parse(file.toFile()).getDocumentElement();

        if (!"accessLog".equals(root.getTagName()) || root.getAttribute("source").isBlank()) {
            throw new IllegalArgumentException("Expected an accessLog with a source");
        }

        var nodes = root.getElementsByTagName("event");
        if (nodes.getLength() == 0) {
            throw new IllegalArgumentException("Expected at least one event");
        }

        //check all events before the importer saves anything
        List<AccessEvent> events = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element event = (Element) nodes.item(i);
            String id = event.getAttribute("id").strip();
            if (id.isEmpty()) {
                throw new IllegalArgumentException("Event ID is missing");
            }
            events.add(new AccessEvent(root.getAttribute("source").strip(), id,
                    OffsetDateTime.parse(requiredText(event, "timestamp")),
                    requiredText(event, "documentRef"), requiredText(event, "action")));
        }
        return events;
    }

    private String requiredText(Element event, String field) {

        //each required field must appear once & have a value
        var fields = event.getElementsByTagName(field);
        if (fields.getLength() == 1) {
            String value = fields.item(0).getTextContent().strip();
            if (!value.isEmpty()) {
                return value;
            }
        }
        throw new IllegalArgumentException("Expected one non-empty " + field + " in each event");
    }

    record AccessEvent(String source, String id, OffsetDateTime timestamp, String documentRef, String action) {
    }
}
