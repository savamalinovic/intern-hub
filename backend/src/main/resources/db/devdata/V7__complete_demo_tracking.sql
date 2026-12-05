-- Synthetic tracking examples for the development profile only.
-- Existing diaries and evaluations are preserved when upgrading a used demo database.
WITH demo_application AS (
    SELECT a.id, a.diary_revision, i.start_date, i.end_date
    FROM applications a
    JOIN students s ON s.id = a.student_id
    JOIN user_accounts student_account ON student_account.id = s.account_id
    JOIN internships i ON i.id = a.internship_id
    JOIN companies c ON c.id = i.company_id
    JOIN user_accounts company_account ON company_account.id = c.account_id
    WHERE student_account.username = 'student.demo'
      AND company_account.username = 'company.demo'
      AND i.title = 'Java Backend Internship'
      AND a.status = 'ACCEPTED'
      AND NOT EXISTS (SELECT 1 FROM weekly_entries e WHERE e.application_id = a.id)
), inserted_entries AS (
    INSERT INTO weekly_entries (application_id, week_start, activities, revision)
    SELECT a.id,
           a.start_date - (EXTRACT(ISODOW FROM a.start_date)::INTEGER - 1) + example.offset_days,
           example.activities,
           a.diary_revision + example.entry_number
    FROM demo_application a
    CROSS JOIN (VALUES
        (0, 1, 'Synthetic example: configured the Java development environment, reviewed the REST API architecture and practised SQL queries.'),
        (7, 2, 'Synthetic example: implemented a validated REST endpoint, wrote integration checks and reviewed feedback with the company mentor.')
    ) AS example(offset_days, entry_number, activities)
    WHERE a.start_date - (EXTRACT(ISODOW FROM a.start_date)::INTEGER - 1) + example.offset_days <= a.end_date
    ON CONFLICT (application_id, week_start) DO NOTHING
    RETURNING application_id, revision
)
UPDATE applications a
SET diary_revision = GREATEST(a.diary_revision, inserted.revision)
FROM (SELECT application_id, MAX(revision) AS revision FROM inserted_entries GROUP BY application_id) inserted
WHERE a.id = inserted.application_id;

INSERT INTO company_evaluations (application_id, feedback, grade)
SELECT a.id, 'Synthetic example: the student communicates clearly, applies review feedback and completes the assigned backend tasks.', 9
FROM applications a
JOIN students s ON s.id = a.student_id
JOIN user_accounts student_account ON student_account.id = s.account_id
JOIN internships i ON i.id = a.internship_id
JOIN companies c ON c.id = i.company_id
JOIN user_accounts company_account ON company_account.id = c.account_id
WHERE student_account.username = 'student.demo'
  AND company_account.username = 'company.demo'
  AND i.title = 'Java Backend Internship'
  AND a.status = 'ACCEPTED'
ON CONFLICT (application_id) DO NOTHING;

INSERT INTO faculty_evaluations (application_id, evaluator_id, feedback, grade)
SELECT a.id, faculty.id, 'Synthetic example: the weekly diary and company feedback demonstrate satisfactory progress and clear technical reporting.', 9
FROM applications a
JOIN students s ON s.id = a.student_id
JOIN user_accounts student_account ON student_account.id = s.account_id
JOIN internships i ON i.id = a.internship_id
JOIN companies c ON c.id = i.company_id
JOIN user_accounts company_account ON company_account.id = c.account_id
CROSS JOIN user_accounts faculty
WHERE student_account.username = 'student.demo'
  AND company_account.username = 'company.demo'
  AND faculty.username = 'faculty.demo'
  AND faculty.role = 'FACULTY'
  AND i.title = 'Java Backend Internship'
  AND a.status = 'ACCEPTED'
ON CONFLICT (application_id) DO NOTHING;
