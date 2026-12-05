package com.internhub.cv.pdf;

import com.internhub.cv.CvModels.Cv;
import com.internhub.cv.CvModels.Education;
import com.internhub.cv.CvModels.Experience;
import com.internhub.cv.CvModels.Photo;
import com.internhub.cv.CvModels.Skill;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

/** Renders a CV using embedded fonts and only the supplied, locally stored data. */
@Component
public class CvPdfRenderer {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    public byte[] render(Cv cv, Photo photo) throws IOException {
        try (PDDocument document = new PDDocument();
             InputStream regular = getClass().getResourceAsStream("/fonts/DejaVuSans.ttf");
             InputStream bold = getClass().getResourceAsStream("/fonts/DejaVuSans-Bold.ttf")) {
            PDFont font = PDType0Font.load(document, regular, true);
            PDFont strong = PDType0Font.load(document, bold, true);
            Layout out = new Layout(document, font, strong, cv.firstName() + " " + cv.lastName());
            try {
                out.start();
                out.text("Europass biografija", strong, 14, new Color(30, 80, 140), 400);
                if (photo != null) out.photo(photo);
                out.text(cv.firstName() + " " + cv.lastName(), strong, 19, new Color(20, 50, 90), 390);
                out.text(join(" | ", cv.email(), cv.phone()), font, 10, Color.DARK_GRAY, 390);
                out.text(join(" | ", cv.address(), cv.indexNumber()), font, 10, Color.DARK_GRAY, 390);
                out.y = Math.min(out.y, 688);
                out.section("O MENI");
                out.text(cv.summary(), font, 10, Color.DARK_GRAY, out.width());
                out.section("RADNO ISKUSTVO");
                for (Experience item : cv.experience()) {
                    out.entry(("INTERNSHIP".equals(item.type()) ? "Praksa" : "Rad") + " | " + dates(item.startDate(), item.endDate()), item.position(), item.organization(), item.description());
                }
                out.section("OBRAZOVANJE I USAVRŠAVANJE");
                for (Education item : cv.education()) {
                    out.entry(("TRAINING".equals(item.type()) ? "Usavršavanje" : "Obrazovanje") + " | " + dates(item.startDate(), item.endDate()), item.qualification(), item.institution(), item.description());
                }
                out.section("VJEŠTINE");
                for (Skill item : cv.skills()) {
                    out.text(item.name(), strong, 11, Color.DARK_GRAY, out.width());
                    out.text(item.description(), font, 10, Color.DARK_GRAY, out.width());
                    out.gap(5);
                }
                out.section("INTERESOVANJA");
                for (String interest : cv.interests()) out.text(interest, font, 10, Color.DARK_GRAY, out.width());
            } finally { out.close(); }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return bytes.toByteArray();
        }
    }

    private static String join(String separator, String... values) {
        return java.util.Arrays.stream(values).filter(v -> v != null && !v.isBlank()).collect(java.util.stream.Collectors.joining(separator));
    }
    private static String dates(LocalDate start, LocalDate end) {
        return (start == null ? "" : start.format(DATE)) + " – " + (end == null ? "Trenutno" : end.format(DATE));
    }

    private static final class Layout implements AutoCloseable {
        private static final float LEFT = 48, RIGHT = 48, BOTTOM = 55;
        private static final Color BLUE = new Color(30, 80, 140);
        private final PDDocument doc;
        private final PDFont font, bold;
        private final String name;
        private PDPageContentStream stream;
        private float y;
        private int pageNumber;
        Layout(PDDocument doc, PDFont font, PDFont bold, String name) { this.doc = doc; this.font = font; this.bold = bold; this.name = name; }
        float width() { return PDRectangle.A4.getWidth() - LEFT - RIGHT; }
        void start() throws IOException { page(); }
        void page() throws IOException {
            if (stream != null) stream.close();
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            stream = new PDPageContentStream(doc, page);
            pageNumber++;
            y = page.getMediaBox().getHeight() - 52;
            if (pageNumber > 1) {
                String label = fit(safe(name, bold), bold, 9, width());
                draw(label, bold, 9, BLUE, LEFT, y);
                y -= 24;
            }
            draw("Stranica " + pageNumber, font, 9, Color.GRAY, LEFT, 30);
        }
        void photo(Photo photo) throws IOException {
            PDImageXObject image = PDImageXObject.createFromByteArray(doc, photo.bytes(), "photo");
            float scale = Math.min(80f / image.getWidth(), 90f / image.getHeight());
            float w = image.getWidth() * scale, h = image.getHeight() * scale;
            stream.drawImage(image, PDRectangle.A4.getWidth() - RIGHT - w, PDRectangle.A4.getHeight() - 48 - h, w, h);
        }
        void section(String title) throws IOException {
            gap(12);
            if (y < BOTTOM + 42) page();
            text(title, bold, 11, BLUE, width());
            stream.setStrokingColor(BLUE);
            stream.moveTo(LEFT, y + 5);
            stream.lineTo(LEFT + width(), y + 5);
            stream.stroke();
            gap(8);
        }
        void entry(String label, String title, String organization, String description) throws IOException {
            text(label, font, 9, BLUE, width());
            text(title, bold, 11, Color.DARK_GRAY, width());
            text(organization, font, 10, Color.DARK_GRAY, width());
            text(description, font, 10, Color.DARK_GRAY, width());
            gap(7);
        }
        void gap(float amount) { y -= amount; }
        void text(String raw, PDFont face, float size, Color color, float maxWidth) throws IOException {
            if (raw == null || raw.isBlank()) return;
            String input = safe(raw, face);
            for (String paragraph : input.split("\\n", -1)) {
                if (paragraph.isEmpty()) { line("", face, size, color); continue; }
                String remaining = paragraph;
                while (!remaining.isEmpty()) {
                    int count = prefixLength(remaining, face, size, maxWidth);
                    if (count < remaining.length()) {
                        int space = remaining.lastIndexOf(' ', count - 1);
                        if (space > 0) count = space;
                    }
                    String part = remaining.substring(0, count).stripTrailing();
                    line(part, face, size, color);
                    remaining = remaining.substring(count).stripLeading();
                }
            }
        }
        void line(String value, PDFont face, float size, Color color) throws IOException {
            if (y < BOTTOM + size) page();
            draw(value, face, size, color, LEFT, y);
            y -= size * 1.45f;
        }
        void draw(String value, PDFont face, float size, Color color, float x, float baseline) throws IOException {
            if (value.isEmpty()) return;
            stream.beginText(); stream.setFont(face, size); stream.setNonStrokingColor(color);
            stream.newLineAtOffset(x, baseline); stream.showText(value); stream.endText();
        }
        String safe(String input, PDFont face) throws IOException {
            StringBuilder result = new StringBuilder();
            String normalized = input.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
            for (int i = 0; i < normalized.length();) {
                int code = normalized.codePointAt(i); i += Character.charCount(code);
                if (code == '\n') { result.append('\n'); continue; }
                if (Character.isISOControl(code)) { result.append(' '); continue; }
                String character = new String(Character.toChars(code));
                try { face.encode(character); result.append(character); }
                catch (IllegalArgumentException ex) { result.append('?'); }
            }
            return result.toString();
        }
        int prefixLength(String input, PDFont face, float size, float maxWidth) throws IOException {
            int end = 0, previous = 0;
            while (end < input.length()) {
                end += Character.charCount(input.codePointAt(end));
                if (face.getStringWidth(input.substring(0, end)) * size / 1000 > maxWidth) return previous == 0 ? end : previous;
                previous = end;
            }
            return end;
        }
        String fit(String value, PDFont face, float size, float maxWidth) throws IOException {
            value = value.replace('\n', ' ');
            return value.substring(0, prefixLength(value, face, size, maxWidth));
        }
        @Override public void close() throws IOException { if (stream != null) stream.close(); }
    }
}
