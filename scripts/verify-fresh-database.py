#!/usr/bin/env python3
"""Verify isolated development and schema-only startup in temporary PostgreSQL schemas."""
from pathlib import Path
import json
import hashlib
import socket
import subprocess
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parent.parent


def sql(statement):
    return subprocess.run(
        ['docker', 'compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub',
         '-d', 'internhub', '-v', 'ON_ERROR_STOP=1', '-At'],
        input=statement, text=True, capture_output=True, check=True, cwd=ROOT).stdout.strip()


def verify(profile):
    schema = 'startup_probe_' + uuid.uuid4().hex[:12]
    with socket.socket() as listener:
        listener.bind(('127.0.0.1', 0))
        port = listener.getsockname()[1]
    log_path = Path('/tmp') / (schema + '.log')
    with log_path.open('w') as log:
        process = subprocess.Popen([
            'java', '-jar', 'backend/target/internhub-backend.jar',
            '--server.address=127.0.0.1', '--server.port=' + str(port),
            '--spring.config.import=', '--internhub.ai.enabled=false',
            '--spring.datasource.url=jdbc:postgresql://localhost:5432/internhub?currentSchema=' + schema,
            '--spring.datasource.username=internhub', '--spring.datasource.password=internhub_dev',
            '--spring.profiles.active=' + profile, '--spring.flyway.schemas=' + schema,
            '--spring.flyway.default-schema=' + schema],
            cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        try:
            for attempt in range(60):
                if process.poll() is not None:
                    raise AssertionError('Fresh startup failed; inspect ' + str(log_path))
                try:
                    with urllib.request.urlopen('http://localhost:' + str(port) + '/api/system/status', timeout=1) as response:
                        assert json.load(response)['database'] == 'UP'
                        break
                except (urllib.error.URLError, TimeoutError):
                    time.sleep(.5)
            else:
                raise AssertionError('Fresh startup timed out; inspect ' + str(log_path))

            expected_versions = '1,2,3,4,5,6,7,8,9' if profile == 'dev' else '1,3,4,5,6'
            assert sql(f"SELECT string_agg(version, ',' ORDER BY installed_rank) FROM {schema}.flyway_schema_history WHERE success AND version IS NOT NULL;") == expected_versions
            for index in ('idx_applications_student_history', 'uq_recommendation_cache'):
                assert sql(f"SELECT count(*) FROM pg_indexes WHERE schemaname='{schema}' AND indexname='{index}';") == '1'
            assert sql(f"SELECT count(*) FROM information_schema.triggers WHERE trigger_schema='{schema}';") == '0'
            assert sql(f"SELECT count(*) FROM information_schema.routines WHERE routine_schema='{schema}';") == '0'
            if profile == 'dev':
                assert sql(f'SELECT count(*) FROM {schema}.user_accounts;') == '17'
                assert sql(f'SELECT count(*) FROM {schema}.students;') == '12'
                assert sql(f'SELECT count(*) FROM {schema}.cv_profiles;') == '12'
                assert sql(f'SELECT count(*) FROM {schema}.companies c JOIN {schema}.user_accounts u ON u.id=c.account_id WHERE u.active;') == '4'
                assert sql(f'SELECT count(*) FROM {schema}.internships;') == '24'
                assert sql(f'SELECT count(*) FROM (SELECT company_id FROM {schema}.internships GROUP BY company_id HAVING count(*)=6) companies;') == '4'
                histogram = sql(f"SELECT string_agg(n::text, ',' ORDER BY n) FROM (SELECT DISTINCT count(a.id) n FROM {schema}.internships i LEFT JOIN {schema}.applications a ON a.internship_id=i.id GROUP BY i.id) counts;")
                assert histogram == '0,1,2,3', histogram
                assert sql(f'SELECT count(DISTINCT status) FROM {schema}.applications;') == '3'
                assert sql(f'SELECT min(credential_version) FROM {schema}.user_accounts;') == '0'
                assert sql(f"SELECT count(*) FROM {schema}.user_accounts WHERE username='company.river' AND active;") == '1'
                demo_student = int(sql(f"SELECT s.id FROM {schema}.students s JOIN {schema}.user_accounts u ON u.id=s.account_id WHERE u.username='student.demo';"))
                demo_cv = int(sql(f'SELECT id FROM {schema}.cv_profiles WHERE student_id={demo_student};'))
                demo_application = int(sql(f"SELECT a.id FROM {schema}.applications a JOIN {schema}.internships i ON i.id=a.internship_id WHERE a.student_id={demo_student} AND a.status='ACCEPTED' AND i.title='Praksa za Java programera';"))
                assert sql(f'SELECT first_name FROM {schema}.cv_profiles WHERE id={demo_cv};') == 'Ana'
                assert sql(f'SELECT type FROM {schema}.cv_education WHERE cv_id={demo_cv};') == 'EDUCATION'
                assert sql(f'SELECT count(*) FROM {schema}.weekly_entries WHERE application_id={demo_application};') == '2'
                assert sql(f'SELECT diary_revision FROM {schema}.applications WHERE id={demo_application};') == '4'
                assert sql(f'SELECT count(*) FROM {schema}.weekly_entries e JOIN {schema}.applications a ON a.id=e.application_id JOIN {schema}.internships i ON i.id=a.internship_id WHERE a.id={demo_application} AND EXTRACT(ISODOW FROM e.week_start)=1 AND e.week_start<=i.end_date AND e.week_start+6>=i.start_date AND e.revision<=a.diary_revision;') == '2'
                for table in ('company_evaluations', 'faculty_evaluations'):
                    assert sql(f'SELECT count(*) FROM {schema}.{table} WHERE application_id={demo_application} AND grade=9 AND revision=2;') == '1'
                manifest = json.loads((ROOT / 'backend/src/main/resources/demo/scenario.json').read_text())
                for student in manifest['students']:
                    photo = ROOT / 'backend/src/main/resources/demo/photos' / (student['photo'] + '.jpg')
                    expected = hashlib.md5(photo.read_bytes()).hexdigest()
                    actual = sql(f"SELECT md5(cv.photo) FROM {schema}.cv_profiles cv JOIN {schema}.students s ON s.id=cv.student_id JOIN {schema}.user_accounts u ON u.id=s.account_id WHERE u.username='{student['username']}' AND cv.photo_content_type='image/jpeg';")
                    assert actual == expected, student['username'] + ' has the wrong demonstration photo'
                print('PASS: fresh dev V1–V9 has four active companies, 24 internships, 12 CVs with assigned photos, all application statuses and a 0–3 applicant distribution.')
                assert sql(f'SELECT revision FROM {schema}.cv_profiles WHERE id={demo_cv};') == '3'
                assert sql(f'SELECT institution FROM {schema}.cv_education WHERE cv_id={demo_cv};') == 'Elektrotehnički fakultet'
                assert sql(f"SELECT count(*) FROM {schema}.internships WHERE title IN ('Praksa za Java programera','Praksa za Angular programera','Praksa iz inženjerstva podataka') AND revision=2;") == '3'
                assert sql(f"SELECT count(*) FROM {schema}.weekly_entries WHERE application_id={demo_application} AND activities LIKE 'Probni primjer:%';") == '2'
                # Reapplying localization preserves edited fields and changes only unchanged demonstration text.
                sql(f"UPDATE {schema}.cv_profiles SET summary='Preserve edited summary' WHERE id={demo_cv}; UPDATE {schema}.cv_education SET institution='Faculty of Electrical Engineering' WHERE cv_id={demo_cv}; UPDATE {schema}.internships SET title='Java Backend Internship',description='Preserve edited advertisement' WHERE title='Praksa za Java programera';")
                localization = (ROOT / 'backend/src/main/resources/db/devdata/V8__localize_demo_content.sql').read_text()
                sql('SET search_path TO ' + schema + ';\n' + localization)
                assert sql(f'SELECT summary FROM {schema}.cv_profiles WHERE id={demo_cv};') == 'Preserve edited summary'
                assert sql(f'SELECT revision FROM {schema}.cv_profiles WHERE id={demo_cv};') == '4'
                assert sql(f'SELECT institution FROM {schema}.cv_education WHERE cv_id={demo_cv};') == 'Elektrotehnički fakultet'
                assert sql(f"SELECT description FROM {schema}.internships WHERE title='Praksa za Java programera';") == 'Preserve edited advertisement'
                assert sql(f"SELECT revision FROM {schema}.internships WHERE title='Praksa za Java programera';") == '3'
                sql('SET search_path TO ' + schema + ';\n' + localization)
                assert sql(f'SELECT revision FROM {schema}.cv_profiles WHERE id={demo_cv};') == '4'
                assert sql(f"SELECT revision FROM {schema}.internships WHERE title='Praksa za Java programera';") == '3'
                print('PASS: Serbian demo localization updates unchanged text, increments revisions and preserves edited content; a repeat makes no further changes.')
                # Reapply the old tracking seed to edited records without replacing saved work.
                sql(f"DELETE FROM {schema}.weekly_entries WHERE application_id={demo_application} AND revision=(SELECT MAX(revision) FROM {schema}.weekly_entries WHERE application_id={demo_application}); UPDATE {schema}.weekly_entries SET activities='Preserve existing student work' WHERE application_id={demo_application}; UPDATE {schema}.company_evaluations SET feedback='Preserve existing company feedback' WHERE application_id={demo_application}; UPDATE {schema}.faculty_evaluations SET grade=8 WHERE application_id={demo_application};")
                demo_migration = (ROOT / 'backend/src/main/resources/db/devdata/V7__complete_demo_tracking.sql').read_text()
                sql('SET search_path TO ' + schema + ';\n' + demo_migration)
                assert sql(f'SELECT count(*) FROM {schema}.weekly_entries WHERE application_id={demo_application};') == '1'
                assert sql(f'SELECT activities FROM {schema}.weekly_entries WHERE application_id={demo_application};') == 'Preserve existing student work'
                assert sql(f'SELECT feedback FROM {schema}.company_evaluations WHERE application_id={demo_application};') == 'Preserve existing company feedback'
                assert sql(f'SELECT grade FROM {schema}.faculty_evaluations WHERE application_id={demo_application};') == '8'
                assert sql(f'SELECT diary_revision FROM {schema}.applications WHERE id={demo_application};') == '4'
                print('PASS: development tracking seed preserves an existing diary, its revision and edited company/faculty evaluations.')
            else:
                for table in ('user_accounts', 'students', 'companies', 'internships', 'weekly_entries',
                              'company_evaluations', 'faculty_evaluations', 'recommendation_runs'):
                    assert sql(f'SELECT count(*) FROM {schema}.{table};') == '0'
                print('PASS: fresh non-dev startup applies schema migrations only, with no demonstration accounts or data; indexes and absence of custom database logic verified.')
        finally:
            process.terminate()
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
            sql('DROP SCHEMA IF EXISTS ' + schema + ' CASCADE;')


if __name__ == '__main__':
    verify('dev')
    verify('production')
