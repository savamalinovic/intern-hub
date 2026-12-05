package db.devdata;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Development-only scenario; discovered exclusively through the dev Flyway location. */
public final class V9__expand_demo_scenario extends BaseJavaMigration {
    private static final String PASSWORD_HASH = "$2b$12$WqaNmgBlPCh1eBO8/x6DTeHVF1pcDIZau2PmoF1ARlhr9S6ks1cPm";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override public void migrate(Context context) throws Exception {
        JsonNode scenario;
        try (InputStream stream = resource("/demo/scenario.json")) { scenario = JSON.readTree(stream); }
        if (scenario.path("companies").size() != 4 || scenario.path("students").size() != 12)
            throw new IllegalStateException("Demo scenario must define four companies and twelve students");
        Map<String, byte[]> photos = Map.of("female", photo("female"), "male", photo("male"));
        Connection connection = context.getConnection();
        LocalDate today;
        try (PreparedStatement statement = connection.prepareStatement("SELECT CURRENT_DATE"); ResultSet rows = statement.executeQuery()) {
            rows.next(); today = rows.getDate(1).toLocalDate();
        }
        List<Long> internships = new ArrayList<>();
        int companyIndex = 0;
        for (JsonNode company : scenario.path("companies")) {
            long companyId = company(connection, company);
            completeInternships(connection, companyId, company, today.plusDays(14 + companyIndex++ * 7));
            internships.addAll(ids(connection, "SELECT id FROM internships WHERE company_id=? ORDER BY id", companyId));
        }
        List<Long> students = new ArrayList<>();
        for (JsonNode student : scenario.path("students")) {
            long studentId = student(connection, student);
            completeCv(connection, studentId, student, photos.get(required(student, "photo")));
            students.add(studentId);
        }
        completeApplications(connection, internships, students);
    }

    private long company(Connection connection, JsonNode company) throws SQLException {
        String username = required(company, "username");
        Long accountId = id(connection, "SELECT id FROM user_accounts WHERE username=?", username);
        if (username.equals("company.river") && accountId == null) {
            accountId = id(connection, "SELECT id FROM user_accounts WHERE username='company.inactive'");
            if (accountId != null) execute(connection,
                    "UPDATE user_accounts SET username=?,active=TRUE,credential_version=credential_version+1 WHERE id=?",
                    username, accountId);
        }
        if (accountId == null) accountId = createAccount(connection, username, "COMPANY");
        requireRole(connection, accountId, "COMPANY");
        execute(connection, "UPDATE user_accounts SET active=TRUE,credential_version=credential_version+1 WHERE id=? AND NOT active", accountId);
        Long companyId = id(connection, "SELECT id FROM companies WHERE account_id=?", accountId);
        if (companyId == null) companyId = insert(connection,
                "INSERT INTO companies(account_id,name,description,email,address) VALUES(?,?,?,?,?) RETURNING id",
                accountId, required(company, "name"), required(company, "description"), required(company, "email"), required(company, "address"));
        if (username.equals("company.river")) execute(connection,
                "UPDATE companies SET description=? WHERE id=? AND description IN ('Inactive example company','Primjer neaktivne kompanije')",
                required(company, "description"), companyId);
        return companyId;
    }

    private void completeInternships(Connection connection, long companyId, JsonNode company, LocalDate start) throws SQLException {
        List<Long> existing = ids(connection, "SELECT id FROM internships WHERE company_id=? ORDER BY id", companyId);
        if (existing.size() > 6) throw new IllegalStateException("Demo company already has more than six advertisements; existing advertisements were preserved");
        int count = existing.size();
        for (JsonNode internship : company.path("internships")) {
            if (count == 6) break;
            if (id(connection, "SELECT id FROM internships WHERE company_id=? AND title=? ORDER BY id LIMIT 1",
                    companyId, required(internship, "title")) != null) continue;
            long internshipId = insert(connection,
                    "INSERT INTO internships(company_id,title,description,requirements,start_date,end_date,status) VALUES(?,?,?,?,?,?,'PUBLISHED') RETURNING id",
                    companyId, required(internship, "title"), required(internship, "description"), required(internship, "requirements"),
                    start.plusDays(count * 3L), start.plusDays(count * 3L + 56));
            for (JsonNode technology : internship.path("technologies")) {
                execute(connection, "INSERT INTO technologies(name) VALUES(?) ON CONFLICT(name) DO NOTHING", technology.asText());
                long technologyId = id(connection, "SELECT id FROM technologies WHERE name=?", technology.asText());
                execute(connection, "INSERT INTO internship_technologies(internship_id,technology_id) VALUES(?,?)", internshipId, technologyId);
            }
            count++;
        }
        if (count != 6) throw new IllegalStateException("Demo scenario did not supply enough distinct advertisements");
    }

    private long student(Connection connection, JsonNode student) throws SQLException {
        String username = required(student, "username");
        Long accountId = id(connection, "SELECT id FROM user_accounts WHERE username=?", username);
        if (accountId == null) accountId = createAccount(connection, username, "STUDENT");
        requireRole(connection, accountId, "STUDENT");
        Long studentId = id(connection, "SELECT id FROM students WHERE account_id=?", accountId);
        if (studentId == null) studentId = insert(connection,
                "INSERT INTO students(account_id,index_number,first_name,last_name,email) VALUES(?,?,?,?,?) RETURNING id",
                accountId, required(student, "indexNumber"), required(student, "firstName"), required(student, "lastName"), required(student, "email"));
        return studentId;
    }

    private void completeCv(Connection connection, long studentId, JsonNode student, byte[] photo) throws SQLException {
        if (photo == null) throw new IllegalStateException("Unknown demonstration photograph mapping");
        Long cvId = id(connection, "SELECT id FROM cv_profiles WHERE student_id=?", studentId);
        if (cvId != null) {
            execute(connection, "UPDATE cv_profiles SET photo=?,photo_content_type='image/jpeg',revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=? AND photo IS NULL", photo, cvId);
            return;
        }
        cvId = insert(connection,
                "INSERT INTO cv_profiles(student_id,summary,first_name,last_name,email,phone,address,photo,photo_content_type) VALUES(?,?,?,?,?,'','Banja Luka',?,'image/jpeg') RETURNING id",
                studentId, required(student, "summary"), required(student, "firstName"), required(student, "lastName"), required(student, "email"), photo);
        execute(connection, "INSERT INTO cv_education(cv_id,institution,qualification,description,start_date,type) VALUES(?,'Elektrotehnički fakultet',?,'Studije računarstva i razvoja informacionih sistema.',?,'EDUCATION')",
                cvId, required(student, "qualification"), LocalDate.of(2023, 10, 1));
        execute(connection, "INSERT INTO cv_experience(cv_id,type,organization,position,description,start_date,end_date) VALUES(?,'INTERNSHIP','Studentski projekat','Član projektnog tima',?,?,?)",
                cvId, required(student, "experience"), LocalDate.of(2025, 3, 1), LocalDate.of(2025, 6, 30));
        for (JsonNode skill : student.path("skills")) {
            execute(connection, "INSERT INTO skills(name) VALUES(?) ON CONFLICT(name) DO NOTHING", skill.asText());
            long skillId = id(connection, "SELECT id FROM skills WHERE name=?", skill.asText());
            execute(connection, "INSERT INTO cv_skills(cv_id,skill_id,description) VALUES(?,?,'Primjena na studentskim projektima.')", cvId, skillId);
        }
        for (JsonNode interest : student.path("interests")) execute(connection,
                "INSERT INTO cv_interests(cv_id,description) VALUES(?,?)", cvId, interest.asText());
    }

    private void completeApplications(Connection connection, List<Long> internships, List<Long> students) throws SQLException {
        int studentPointer = 0;
        int created = 0;
        String[] statuses = {"PENDING", "ACCEPTED", "REJECTED"};
        for (int index = 0; index < internships.size(); index++) {
            long internshipId = internships.get(index);
            Set<Long> existing = new HashSet<>(ids(connection, "SELECT student_id FROM applications WHERE internship_id=?", internshipId));
            if (existing.size() > 3) throw new IllegalStateException("An advertisement already has more than three applicants; existing history was preserved");
            int target = Math.max(existing.size(), (index + 1) % 4);
            int attempts = 0;
            while (existing.size() < target && attempts++ < students.size()) {
                long studentId = students.get(studentPointer++ % students.size());
                if (!existing.add(studentId)) continue;
                String status = statuses[created++ % statuses.length];
                execute(connection, "INSERT INTO applications(student_id,internship_id,status,decided_at) VALUES(?,?,?,CASE WHEN ?='PENDING' THEN NULL ELSE CURRENT_TIMESTAMP END)",
                        studentId, internshipId, status, status);
            }
            if (existing.size() != target) throw new IllegalStateException("Unable to complete the demonstration applicant distribution");
        }
    }

    private long createAccount(Connection connection, String username, String role) throws SQLException {
        return insert(connection, "INSERT INTO user_accounts(username,password_hash,role,active) VALUES(?,?,?,TRUE) RETURNING id", username, PASSWORD_HASH, role);
    }

    private void requireRole(Connection connection, long accountId, String role) throws SQLException {
        if (id(connection, "SELECT id FROM user_accounts WHERE id=? AND role=?", accountId, role) == null)
            throw new IllegalStateException("A demonstration username belongs to a different role");
    }

    private static String required(JsonNode node, String key) {
        String value = node.path(key).asText();
        if (value.isBlank()) throw new IllegalStateException("Missing demonstration field: " + key);
        return value;
    }

    private static InputStream resource(String name) throws IOException {
        InputStream stream = V9__expand_demo_scenario.class.getResourceAsStream(name);
        if (stream == null) throw new IOException("Missing demonstration resource: " + name);
        return stream;
    }

    private static byte[] photo(String name) throws IOException {
        try (InputStream stream = resource("/demo/photos/" + name + ".jpg")) {
            byte[] bytes = stream.readNBytes(2_097_153);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (bytes.length > 2_097_152 || image == null || image.getWidth() > 2048 || image.getHeight() > 2048)
                throw new IOException("Invalid demonstration photograph: " + name);
            return bytes;
        }
    }

    private static PreparedStatement statement(Connection connection, String sql, Object... values) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        for (int index = 0; index < values.length; index++) {
            if (values[index] instanceof byte[] bytes) statement.setBytes(index + 1, bytes);
            else statement.setObject(index + 1, values[index]);
        }
        return statement;
    }

    private static void execute(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = statement(connection, sql, values)) { statement.executeUpdate(); }
    }

    private static Long id(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = statement(connection, sql, values); ResultSet rows = statement.executeQuery()) {
            return rows.next() ? rows.getLong(1) : null;
        }
    }

    private static long insert(Connection connection, String sql, Object... values) throws SQLException {
        Long id = id(connection, sql, values);
        if (id == null) throw new SQLException("Demonstration insert did not return an identifier");
        return id;
    }

    private static List<Long> ids(Connection connection, String sql, Object... values) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = statement(connection, sql, values); ResultSet rows = statement.executeQuery()) {
            while (rows.next()) ids.add(rows.getLong(1));
        }
        return ids;
    }
}
