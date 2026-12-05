package com.internhub.internships;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import static com.internhub.internships.InternshipModels.*;
import static org.assertj.core.api.Assertions.*;

class RssWriterTest {
    private final RssWriter writer = new RssWriter("http://localhost:8080/", "http://localhost:4200/", "Internships & opportunities", "Current internships");

    @Test
    void rssRoundTripsUnicodeEscapesXmlAndProtectsTheHtmlDescriptionContext() throws Exception {
        var internship = new Internship(7, 3, "A & B <company> 😀\uFFFE", "Java <backend> & 😀", "<script>alert('x')</script> & text",
                "Use <b>Java</b>", LocalDate.of(2026, 11, 19), LocalDate.of(2027, 1, 31), Status.PUBLISHED,
                1, Instant.parse("2026-11-19T12:30:00Z"), List.of("C++", "A&B"));
        byte[] bytes = writer.write(List.of(internship));
        Document xml = parse(bytes);
        assertThat(xml.getDocumentElement().getTagName()).isEqualTo("rss");
        assertThat(xml.getDocumentElement().getAttribute("version")).isEqualTo("2.0");
        assertThat(xml.getElementsByTagName("item").getLength()).isEqualTo(1);
        var item = (org.w3c.dom.Element) xml.getElementsByTagName("item").item(0);
        assertThat(item.getElementsByTagName("title").item(0).getTextContent()).isEqualTo(internship.title());
        assertThat(item.getElementsByTagName("description").item(0).getTextContent())
                .contains("Kompanija: A &amp; B &lt;company&gt; 😀�", "&lt;script&gt;", "Use &lt;b&gt;Java&lt;/b&gt;", "A&amp;B", "2027-01-31")
                .doesNotContain("<script>", "<b>");
        assertThat(item.getElementsByTagName("link").item(0).getTextContent()).isEqualTo("http://localhost:8080/api/public/internships/7");
        var guid = (org.w3c.dom.Element) item.getElementsByTagName("guid").item(0);
        assertThat(guid.getTextContent()).isEqualTo("http://localhost:8080/api/public/internships/7");
        assertThat(guid.getAttribute("isPermaLink")).isEqualTo("true");
        assertThat(item.getElementsByTagName("pubDate").item(0).getTextContent()).isEqualTo("Thu, 19 Nov 2026 12:30:00 GMT");
        assertThat(new String(bytes, StandardCharsets.UTF_8)).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
    }

    @Test
    void emptyFeedRemainsValidRssWithARealWebsiteChannelLink() throws Exception {
        Document xml = parse(writer.write(List.of()));
        assertThat(xml.getElementsByTagName("item").getLength()).isZero();
        assertThat(xml.getElementsByTagName("link").item(0).getTextContent()).isEqualTo("http://localhost:4200/");
        assertThat(xml.getElementsByTagName("title").item(0).getTextContent()).isEqualTo("Internships & opportunities");
    }

    @Test
    void configuredUrlsRejectCredentialsAndUnsupportedSchemes() {
        for (String url : List.of("javascript:alert(1)", "/relative", "https://user:password@example.com", "http://localhost:8080/?token=secret", "http://localhost:8080/#fragment"))
            assertThatThrownBy(() -> new RssWriter(url, "http://localhost:4200/", "title", "desc")).isInstanceOf(IllegalArgumentException.class);
    }

    private Document parse(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }
}
