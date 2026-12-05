package com.internhub.faculty;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import static com.internhub.faculty.FacultyModels.*;

@Component
public class StudentCsvReader {
    private static final List<String> HEADERS = List.of("username", "password", "indexNumber", "firstName", "lastName", "email");
    private final int maxBytes;
    private final int maxRows;

    public StudentCsvReader(@Value("${internhub.faculty.import.max-bytes:1048576}") int maxBytes,
            @Value("${internhub.faculty.import.max-rows:100}") int maxRows) {
        if (maxBytes < 1 || maxRows < 1) throw new IllegalArgumentException("CSV limits must be positive");
        this.maxBytes = maxBytes;
        this.maxRows = maxRows;
    }

    public Parsed read(MultipartFile file) {
        if (file == null || file.isEmpty()) return error(1, "Izaberite CSV datoteku koja nije prazna");
        if (file.getSize() > maxBytes) return error(1, "CSV datoteka je veća od dozvoljene veličine");
        byte[] bytes;
        try (var stream = file.getInputStream()) {
            bytes = stream.readNBytes(maxBytes + 1);
        } catch (IOException exception) {
            return error(1, "CSV datoteka nije mogla biti pročitana");
        }
        if (bytes.length > maxBytes) return error(1, "CSV datoteka je veća od dozvoljene veličine");
        String contents;
        try {
            contents = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException exception) {
            return error(1, "CSV datoteka mora koristiti UTF-8 kodiranje");
        }
        if (contents.startsWith("\uFEFF")) contents = contents.substring(1);
        List<Row> rows = new ArrayList<>();
        List<ImportError> errors = new ArrayList<>();
        long rowNumber = 1;
        var format = CSVFormat.RFC4180.builder().setIgnoreEmptyLines(false).get();
        try (var parser = format.parse(new StringReader(contents))) {
            var iterator = parser.iterator();
            if (!iterator.hasNext() || !iterator.next().toList().equals(HEADERS))
                return error(1, "Zaglavlje CSV datoteke mora biti: username,password,indexNumber,firstName,lastName,email");
            while (true) {
                rowNumber++;
                if (!iterator.hasNext()) break;
                var record = iterator.next();
                if (rowNumber - 1 > maxRows) return error(rowNumber, "CSV datoteka ima više redova od dozvoljenog broja");
                if (record.size() != HEADERS.size()) {
                    errors.add(new ImportError(rowNumber, "Svaki red mora sadržati tačno šest polja"));
                    continue;
                }
                var student = new CreateStudent(record.get(0), record.get(1), record.get(2), record.get(3), record.get(4), record.get(5));
                try {
                    FacultyValidation.student(student);
                    rows.add(new Row(rowNumber, student));
                } catch (FacultyException exception) {
                    errors.add(new ImportError(rowNumber, exception.getMessage()));
                }
            }
        } catch (IOException | RuntimeException exception) {
            // Parser exceptions may embed source fields, including passwords. Never expose their text.
            return error(rowNumber, "CSV datoteka sadrži neispravno oblikovane podatke");
        }
        if (rows.isEmpty() && errors.isEmpty()) errors.add(new ImportError(2, "CSV datoteka mora sadržati najmanje jedan red sa podacima o studentu"));
        return new Parsed(List.copyOf(rows), List.copyOf(errors));
    }

    private Parsed error(long row, String message) { return new Parsed(List.of(), List.of(new ImportError(row, message))); }
    public record Row(long number, CreateStudent student) {
        @Override public String toString() { return "Row[number=" + number + ", student=redacted]"; }
    }
    public record Parsed(List<Row> rows, List<ImportError> errors) {}
}
