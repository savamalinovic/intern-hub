package com.internhub.cv.pdf;

import static org.junit.jupiter.api.Assertions.*;

import com.internhub.cv.CvModels.Cv;
import com.internhub.cv.CvModels.Education;
import com.internhub.cv.CvModels.Experience;
import com.internhub.cv.CvModels.Photo;
import com.internhub.cv.CvModels.Skill;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

class CvPdfRendererTest {
    private final CvPdfRenderer renderer = new CvPdfRenderer();

    @Test
    void embedsUnicodeSectionsAndPhoto() throws Exception {
        BufferedImage image = new BufferedImage(20, 40, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        Cv cv = cv("ČĆŽŠĐ čćžšđ Љубав \uDBFF\uDFFF", true);
        try (PDDocument document = Loader.loadPDF(renderer.render(cv, new Photo(bytes.toByteArray(), "image/png")))) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("ČĆŽŠĐ čćžšđ Љубав ?"), text);
            for (String section : List.of("Europass biografija", "O MENI", "RADNO ISKUSTVO", "OBRAZOVANJE I USAVRŠAVANJE", "VJEŠTINE", "INTERESOVANJA", "Praksa", "Usavršavanje", "01.01.2020", "Trenutno")) {
                assertTrue(text.contains(section), section);
            }
            boolean hasImage = false;
            for (PDPage page : document.getPages()) {
                for (var name : page.getResources().getXObjectNames()) {
                    if (page.getResources().getXObject(name) instanceof PDImageXObject) hasImage = true;
                }
            }
            assertTrue(hasImage);
        }
    }

    @Test
    void wrapsLongWordsAndFlowsAcrossPagesWithoutLosingText() throws Exception {
        String longWord = "Longword".repeat(110);
        String summary = ("Paragraph čćžšđ\n" + longWord + "\n").repeat(25) + "ENDMARKER";
        try (PDDocument document = Loader.loadPDF(renderer.render(cv(summary, false), null))) {
            assertTrue(document.getNumberOfPages() > 1);
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("ENDMARKER"));
            assertTrue(text.contains("Stranica " + document.getNumberOfPages()));
            assertTrue(text.replaceAll("\\s", "").contains(longWord));
            BoundsStripper bounds = new BoundsStripper();
            bounds.getText(document);
            assertFalse(bounds.outsidePage, "Text must remain inside the page margins");
        }
    }

    private static final class BoundsStripper extends PDFTextStripper {
        boolean outsidePage;
        BoundsStripper() throws java.io.IOException { }
        @Override protected void processTextPosition(TextPosition position) {
            if (position.getXDirAdj() < 0 || position.getXDirAdj() + position.getWidthDirAdj() > 595.3f
                    || position.getYDirAdj() < 0 || position.getYDirAdj() > 841.9f) outsidePage = true;
            super.processTextPosition(position);
        }
    }

    private Cv cv(String summary, boolean hasPhoto) {
        LocalDate start = LocalDate.of(2020, 1, 1);
        return new Cv(17, "IB123", "Čedo", "Živković", "student@example.test", "123", "Sarajevo", summary, 1, hasPhoto,
                List.of(new Education("TRAINING", "School", "Degree", "Education details", start, null)),
                List.of(new Experience("INTERNSHIP", "Company", "Developer", "Work details", start, null)),
                List.of(new Skill("Java", "Programming")), List.of("Music"));
    }
}
