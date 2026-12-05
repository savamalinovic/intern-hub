package com.internhub.faculty;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.assertThat;

class StudentCsvReaderTest {
    static final String HEADER = "username,password,indexNumber,firstName,lastName,email\r\n";
    private final StudentCsvReader reader = new StudentCsvReader(1048576, 100);

    @Test
    void readsUtf8BomQuotedCommasAndMultilinePasswordUsingRfc4180() {
        var parsed = reader.read(file("\uFEFF" + HEADER + "student.one,\"secret,\"\"quote\"\"\nline\",2026/1,Amélie,Smith,one@example.com\r\n"));
        assertThat(parsed.errors()).isEmpty();
        assertThat(parsed.rows()).hasSize(1);
        assertThat(parsed.rows().getFirst().student().password()).isEqualTo("secret,\"quote\"\nline");
        assertThat(parsed.rows().getFirst().student().firstName()).isEqualTo("Amélie");
        assertThat(parsed.toString()).doesNotContain("secret", "student.one");
    }

    @Test
    void rejectsWrongHeadersMissingColumnsAndBlankRows() {
        assertThat(reader.read(file(HEADER.replace("username", "Username") + validRow())).errors()).hasSize(1);
        assertThat(reader.read(file(HEADER + "one,password-123,index,First,Last\r\n")).errors().getFirst().row()).isEqualTo(2);
        assertThat(reader.read(file(HEADER + "\r\n")).errors().getFirst().row()).isEqualTo(2);
        assertThat(reader.read(file(HEADER)).errors().getFirst().message()).contains("najmanje jedan");
        assertThat(reader.read(file(" ")).errors()).isNotEmpty();
    }

    @Test
    void rejectsInvalidUtf8SizeAndRowLimits() {
        var invalidUtf8 = new MockMultipartFile("file", "students.csv", "text/csv", new byte[] {(byte) 0xC3, 0x28});
        assertThat(reader.read(invalidUtf8).errors().getFirst().message()).contains("UTF-8");
        assertThat(new StudentCsvReader(10, 100).read(file(HEADER)).errors().getFirst().message()).contains("dozvoljene veličine");
        assertThat(new StudentCsvReader(1048576, 1).read(file(HEADER + validRow() + validRow())).errors().getFirst().row()).isEqualTo(3);
    }

    @Test
    void malformedQuotedRecordsNeverEchoPasswords() {
        var parsed = reader.read(file(HEADER + "one,\"TOP-SECRET-PASSWORD,index,First,Last,one@example.com\r\n"));
        assertThat(parsed.errors()).hasSize(1);
        assertThat(parsed.errors().getFirst().row()).isEqualTo(2);
        assertThat(parsed.toString()).doesNotContain("TOP-SECRET", "one@example.com");
    }

    @Test
    void collectsSafeRowValidationErrorsBeforeMutation() {
        var parsed = reader.read(file(HEADER + "one,short,2026/1,First,Last,one@example.com\r\n"
                + "two,password-123,2026/2,First,Last,invalid-email\r\n"));
        assertThat(parsed.errors()).hasSize(2);
        assertThat(parsed.errors()).extracting(FacultyModels.ImportError::row).containsExactly(2L, 3L);
        assertThat(parsed.rows()).isEmpty();
        assertThat(parsed.toString()).doesNotContain("password-123", "short", "invalid-email");
    }

    static MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "students.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }
    private String validRow() { return "one,password-123,2026/1,First,Last,one@example.com\r\n"; }
}
