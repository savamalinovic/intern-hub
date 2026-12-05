package com.internhub.internships;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import static com.internhub.internships.InternshipModels.*;

@Component
public class RssWriter {
    private final String publicBaseUrl;
    private final String siteUrl;
    private final String title;
    private final String description;

    public RssWriter(@Value("${internhub.public-base-url:http://localhost:8080}") String publicBaseUrl,
            @Value("${internhub.rss.site-url:http://localhost:4200/}") String siteUrl,
            @Value("${internhub.rss.title:InternHub prakse}") String title,
            @Value("${internhub.rss.description:Objavljene prakse aktivnih kompanija}") String description) {
        this.publicBaseUrl = absoluteUrl(publicBaseUrl).replaceAll("/+$", "");
        this.siteUrl = absoluteUrl(siteUrl);
        this.title = title;
        this.description = description;
    }

    public byte[] write(List<Internship> internships) {
        var output = new ByteArrayOutputStream();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newFactory().createXMLStreamWriter(output, StandardCharsets.UTF_8.name());
            try {
                xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
                xml.writeStartElement("rss");
                xml.writeAttribute("version", "2.0");
                xml.writeStartElement("channel");
                element(xml, "title", title);
                element(xml, "link", siteUrl);
                element(xml, "description", description);
                element(xml, "language", "sr-Latn");
                for (Internship internship : internships) {
                    String link = publicBaseUrl + "/api/public/internships/" + internship.id();
                    xml.writeStartElement("item");
                    element(xml, "title", internship.title());
                    element(xml, "link", link);
                    xml.writeStartElement("guid");
                    xml.writeAttribute("isPermaLink", "true");
                    xml.writeCharacters(link);
                    xml.writeEndElement();
                    String details = "Kompanija: " + internship.companyName() + "\n\n" + internship.description()
                            + "\n\nUslovi: " + internship.requirements()
                            + "\nTehnologije: " + String.join(", ", internship.technologies())
                            + "\nPočetak: " + internship.startDate() + "\nZavršetak: " + internship.endDate();
                    // RSS descriptions may be rendered as HTML after XML decoding. Encode plain text
                    // for that HTML context, then let StAX escape it for the surrounding XML context.
                    element(xml, "description", htmlText(details));
                    element(xml, "pubDate", DateTimeFormatter.RFC_1123_DATE_TIME
                            .format(internship.createdAt().atZone(ZoneId.of("GMT"))));
                    xml.writeEndElement();
                }
                xml.writeEndElement();
                xml.writeEndElement();
                xml.writeEndDocument();
                xml.flush();
            } finally { xml.close(); }
            return output.toByteArray();
        } catch (XMLStreamException exception) { throw new FeedException(exception); }
    }

    private static void element(XMLStreamWriter xml, String name, String value) throws XMLStreamException {
        xml.writeStartElement(name);
        xml.writeCharacters(xmlText(value));
        xml.writeEndElement();
    }
    private static String htmlText(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
    // Older company profiles are not constrained to XML 1.0 characters.
    private static String xmlText(String text) {
        var safe = new StringBuilder();
        text.codePoints().forEach(codePoint -> safe.appendCodePoint(
                codePoint == 9 || codePoint == 10 || codePoint == 13
                || codePoint >= 0x20 && codePoint <= 0xD7FF
                || codePoint >= 0xE000 && codePoint <= 0xFFFD
                || codePoint >= 0x10000 && codePoint <= 0x10FFFF ? codePoint : 0xFFFD));
        return safe.toString();
    }
    private static String absoluteUrl(String url) {
        URI uri = URI.create(url);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null)
            throw new IllegalArgumentException("Public feed URLs must be absolute HTTP(S) URLs without credentials, query or fragment");
        return uri.toASCIIString();
    }
    static final class FeedException extends RuntimeException {
        FeedException(Throwable cause) { super("Feed could not be generated", cause); }
    }
}
