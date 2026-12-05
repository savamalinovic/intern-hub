-- Translate unchanged demonstration text only; keep user edits and history.
UPDATE companies c SET description = CASE description
    WHEN 'Software engineering internships' THEN 'Studentske prakse iz softverskog inženjerstva'
    ELSE 'Primjer neaktivne kompanije' END
FROM user_accounts u
WHERE u.id = c.account_id AND (
    (u.username = 'company.demo' AND c.description = 'Software engineering internships') OR
    (u.username = 'company.inactive' AND c.description = 'Inactive example company'));

WITH labels (old_title, title, old_description, description, old_requirements, requirements) AS (VALUES
    ('Java Backend Internship', 'Praksa za Java programera',
     'Build REST services using Java and Spring Boot.', 'Razvoj REST servisa pomoću Jave i Spring Boota.',
     'Basic Java and SQL', 'Osnovno poznavanje Jave i SQL-a'),
    ('Angular Frontend Internship', 'Praksa za Angular programera',
     'Build accessible interfaces using Angular and TypeScript.', 'Razvoj pristupačnih korisničkih interfejsa pomoću Angulara i TypeScripta.', '', ''),
    ('Data Engineering Internship', 'Praksa iz inženjerstva podataka',
     'Explore data modelling with PostgreSQL.', 'Upoznavanje s modelovanjem podataka u PostgreSQL-u.', '', '')
)
UPDATE internships i
SET title = CASE WHEN i.title = l.old_title THEN l.title ELSE i.title END,
    description = CASE WHEN i.description = l.old_description THEN l.description ELSE i.description END,
    requirements = CASE WHEN i.requirements = l.old_requirements THEN l.requirements ELSE i.requirements END,
    revision = i.revision + 1
FROM labels l, companies c, user_accounts u
WHERE i.company_id = c.id AND c.account_id = u.id AND u.username = 'company.demo'
  AND (i.title = l.old_title OR i.description = l.old_description
       OR (l.old_requirements <> '' AND i.requirements = l.old_requirements))
  AND EXISTS (SELECT 1 FROM applications a JOIN students s ON s.id = a.student_id
              JOIN user_accounts student_account ON student_account.id = s.account_id
              WHERE a.internship_id = i.id AND student_account.username = 'student.demo');

UPDATE cv_profiles cv
SET summary = CASE WHEN cv.summary = 'Software engineering student interested in Java, Angular and web development.'
                   THEN 'Student softverskog inženjerstva zainteresovan za Javu, Angular i razvoj veb-aplikacija.' ELSE cv.summary END,
    revision = cv.revision + 1, updated_at = CURRENT_TIMESTAMP
FROM students s, user_accounts u
WHERE cv.student_id = s.id AND s.account_id = u.id AND u.username = 'student.demo'
  AND (cv.summary = 'Software engineering student interested in Java, Angular and web development.'
       OR EXISTS (SELECT 1 FROM cv_education e WHERE e.cv_id = cv.id AND
                  (e.institution = 'Faculty of Electrical Engineering' OR e.qualification = 'Software Engineering'))
       OR EXISTS (SELECT 1 FROM cv_interests interest WHERE interest.cv_id = cv.id AND interest.description = 'Web application development'));

UPDATE cv_education e
SET institution = CASE WHEN e.institution = 'Faculty of Electrical Engineering' THEN 'Elektrotehnički fakultet' ELSE e.institution END,
    qualification = CASE WHEN e.qualification = 'Software Engineering' THEN 'Softversko inženjerstvo' ELSE e.qualification END
FROM cv_profiles cv, students s, user_accounts u
WHERE e.cv_id = cv.id AND cv.student_id = s.id AND s.account_id = u.id AND u.username = 'student.demo'
  AND (e.institution = 'Faculty of Electrical Engineering' OR e.qualification = 'Software Engineering');

UPDATE cv_interests interest SET description = 'Razvoj veb-aplikacija'
FROM cv_profiles cv, students s, user_accounts u
WHERE interest.cv_id = cv.id AND cv.student_id = s.id AND s.account_id = u.id AND u.username = 'student.demo'
  AND interest.description = 'Web application development';

WITH labels (original, translated) AS (VALUES
    ('Synthetic example: configured the Java development environment, reviewed the REST API architecture and practised SQL queries.',
     'Probni primjer: podešeno je razvojno okruženje za Javu, pregledana arhitektura REST servisa i vježbani SQL upiti.'),
    ('Synthetic example: implemented a validated REST endpoint, wrote integration checks and reviewed feedback with the company mentor.',
     'Probni primjer: razvijen je REST servis s validacijom, napisane su integracione provjere i razmotrene povratne informacije mentora iz kompanije.')
), localized AS (
    SELECT e.id, e.application_id, l.translated, a.diary_revision,
           ROW_NUMBER() OVER (PARTITION BY a.id ORDER BY e.id)::INTEGER AS sequence
    FROM weekly_entries e JOIN labels l ON e.activities = l.original
    JOIN applications a ON a.id = e.application_id JOIN students s ON s.id = a.student_id
    JOIN user_accounts u ON u.id = s.account_id WHERE u.username = 'student.demo'
), changed AS (
    UPDATE weekly_entries e
    SET activities = l.translated, revision = l.diary_revision + l.sequence, updated_at = CURRENT_TIMESTAMP
    FROM localized l WHERE e.id = l.id RETURNING e.application_id, e.revision
)
UPDATE applications a SET diary_revision = c.revision
FROM (SELECT application_id, MAX(revision) AS revision FROM changed GROUP BY application_id) c
WHERE a.id = c.application_id;

UPDATE company_evaluations e
SET feedback = 'Probni primjer: student jasno komunicira, primjenjuje povratne informacije i završava dodijeljene zadatke na razvoju serverskog dijela aplikacije.',
    revision = e.revision + 1, updated_at = CURRENT_TIMESTAMP
FROM applications a, students s, user_accounts u
WHERE e.application_id = a.id AND a.student_id = s.id AND s.account_id = u.id AND u.username = 'student.demo'
  AND e.feedback = 'Synthetic example: the student communicates clearly, applies review feedback and completes the assigned backend tasks.';

UPDATE faculty_evaluations e
SET feedback = 'Probni primjer: sedmični dnevnik i povratne informacije kompanije pokazuju zadovoljavajući napredak i jasno tehničko izvještavanje.',
    revision = e.revision + 1, updated_at = CURRENT_TIMESTAMP
FROM applications a, students s, user_accounts u
WHERE e.application_id = a.id AND a.student_id = s.id AND s.account_id = u.id AND u.username = 'student.demo'
  AND e.feedback = 'Synthetic example: the weekly diary and company feedback demonstrate satisfactory progress and clear technical reporting.';
