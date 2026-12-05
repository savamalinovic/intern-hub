package com.internhub.cv;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

class CvPhotoSanitizerTest {
    private final CvPhotoSanitizer sanitizer = new CvPhotoSanitizer();
    @Test
    void detectsPngAndJpegFromActualContentAndDropsTrailingPayload() throws Exception {
        for (String format : new String[] {"PNG", "JPEG"}) {
            byte[] original = image(format, 12, 10);
            byte[] marker = "private-location-metadata".getBytes(StandardCharsets.UTF_8);
            byte[] upload = Arrays.copyOf(original, original.length + marker.length);
            System.arraycopy(marker, 0, upload, original.length, marker.length);
            var safe = sanitize(upload, "application/x-untrusted");
            assertThat(safe.contentType()).isEqualTo(format.equals("PNG") ? "image/png" : "image/jpeg");
            assertThat(new String(safe.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("private-location-metadata");
            assertThat(ImageIO.read(new java.io.ByteArrayInputStream(safe.bytes())).getWidth()).isEqualTo(12);
        }
    }
    @Test
    void stripsEmbeddedPngTextMetadata() throws Exception {
        var writer = ImageIO.getImageWritersByFormatName("PNG").next();
        var buffer = new ByteArrayOutputStream();
        try (var output = new javax.imageio.stream.MemoryCacheImageOutputStream(buffer)) {
            writer.setOutput(output);
            var image = new BufferedImage(5, 5, BufferedImage.TYPE_INT_RGB);
            var metadata = writer.getDefaultImageMetadata(javax.imageio.ImageTypeSpecifier.createFromRenderedImage(image), writer.getDefaultWriteParam());
            var root = new javax.imageio.metadata.IIOMetadataNode("javax_imageio_png_1.0");
            var text = new javax.imageio.metadata.IIOMetadataNode("tEXt");
            var entry = new javax.imageio.metadata.IIOMetadataNode("tEXtEntry");
            entry.setAttribute("keyword", "Comment");
            entry.setAttribute("value", "private-location-metadata");
            text.appendChild(entry); root.appendChild(text);
            metadata.mergeTree("javax_imageio_png_1.0", root);
            writer.write(null, new javax.imageio.IIOImage(image, null, metadata), writer.getDefaultWriteParam());
        } finally { writer.dispose(); }
        assertThat(new String(buffer.toByteArray(), StandardCharsets.ISO_8859_1)).contains("private-location-metadata");
        assertThat(new String(sanitize(buffer.toByteArray(), "image/png").bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("private-location-metadata");
    }
    @Test
    void rejectsMislabeledTextGifAndTruncatedImage() throws Exception {
        for (byte[] bytes : new byte[][] {"fake image".getBytes(StandardCharsets.UTF_8), image("GIF", 5, 5), Arrays.copyOf(image("PNG", 5, 5), 24)})
            assertThatThrownBy(() -> sanitize(bytes, "image/png")).isInstanceOf(CvException.class);
    }
    @Test
    void rejectsDimensionBombFromHeaderBeforeDecode() throws Exception {
        byte[] png = image("PNG", 1, 1);
        // ImageReader can read IHDR dimensions without inflating pixel data or checking its CRC.
        png[16] = 0x7f; png[17] = (byte) 0xff; png[18] = (byte) 0xff; png[19] = (byte) 0xff;
        assertThatThrownBy(() -> sanitize(png, "image/png")).isInstanceOf(CvException.class)
                .hasMessageContaining("Dimenzije");
    }
    @Test
    void rejectsOversizedInputsAndConfiguredPixelLimit() throws Exception {
        assertThatThrownBy(() -> sanitize(new byte[2097153], "image/png")).isInstanceOf(CvException.class)
                .extracting(e -> ((CvException) e).status().value()).isEqualTo(413);
        var upload = new MockMultipartFile("photo", "image.png", "image/png", image("PNG", 5, 5));
        assertThatThrownBy(() -> sanitizer.sanitize(upload, 2097152, 2048, 24)).isInstanceOf(CvException.class).hasMessageContaining("Dimenzije");
    }
    private CvModels.Photo sanitize(byte[] bytes, String type) {
        return sanitizer.sanitize(new MockMultipartFile("photo", "ignored-name.exe", type, bytes), 2097152, 2048, 4194304);
    }
    private byte[] image(String format, int width, int height) throws Exception {
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output)).isTrue();
        return output.toByteArray();
    }
}
