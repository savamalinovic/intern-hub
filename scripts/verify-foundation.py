#!/usr/bin/env python3
"""Check a running local foundation; failed SQL checks roll back automatically."""
import json
from pathlib import Path
import subprocess
import urllib.request

ROOT = Path(__file__).resolve().parent.parent


def sql(statement, *, succeeds=True):
    result = subprocess.run(
        ['docker', 'compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub',
         '-d', 'internhub', '-v', 'ON_ERROR_STOP=1', '-At'],
        input=statement, text=True, capture_output=True, cwd=ROOT)
    if succeeds and result.returncode:
        raise AssertionError(result.stderr)
    if not succeeds:
        assert result.returncode != 0, 'Database accepted invalid data'
        assert 'violates' in result.stderr, result.stderr
    return result.stdout.strip()


def page(url):
    with urllib.request.urlopen(url, timeout=15) as response:
        assert response.status == 200, url
        return response.read().decode()


status = json.loads(page('http://localhost:8080/api/system/status'))
assert status == {'application': 'InternHub', 'status': 'UP', 'database': 'UP'}, status
for portal in ('faculty', 'company'):
    content = page(f'http://localhost:8081/{portal}/')
    assert 'InternHub' in content and 'password' in content.lower(), portal
    assert '<%' not in content, 'JSP source was not rendered'
    assert page(f'http://localhost:8081/{portal}/assets/styles.css')
assert 'app-root' in page('http://localhost:4200')
assert json.loads(page('http://localhost:4200/api/system/status')) == status
assert sql('SELECT count(*) FROM user_accounts;') == '17'
assert sql('SELECT count(DISTINCT status) FROM applications;') == '3'
assert sql('SELECT count(*) FROM companies;') == '4'
assert sql('SELECT count(*) FROM internships;') == '24'
assert sql('SELECT count(*) FROM students;') == '12'
assert sql('SELECT count(*) FROM cv_profiles WHERE photo IS NOT NULL;') == '12'
assert sql('SELECT count(*) FROM (SELECT company_id FROM internships GROUP BY company_id HAVING count(*)=6) c;') == '4'
assert sql("SELECT string_agg(n::text, ',' ORDER BY n) FROM (SELECT DISTINCT count(a.id) n FROM internships i LEFT JOIN applications a ON a.internship_id=i.id GROUP BY i.id) counts;") == '0,1,2,3'
assert sql("SELECT count(*) FROM information_schema.triggers WHERE trigger_schema='public';") == '0'
assert sql("SELECT count(*) FROM information_schema.routines WHERE routine_schema='public';") == '0'
assert sql('SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL;') == '9'
assert sql("SELECT count(*) FROM applications a JOIN students s ON s.id=a.student_id JOIN user_accounts u ON u.id=s.account_id WHERE u.username='student.demo' AND a.status='ACCEPTED' AND EXISTS (SELECT 1 FROM weekly_entries e WHERE e.application_id=a.id) AND EXISTS (SELECT 1 FROM company_evaluations e WHERE e.application_id=a.id) AND EXISTS (SELECT 1 FROM faculty_evaluations e WHERE e.application_id=a.id);") == '1'
sql("BEGIN; UPDATE applications SET status='UNKNOWN'; ROLLBACK;", succeeds=False)
sql("BEGIN; INSERT INTO applications(student_id,internship_id) SELECT student_id,internship_id FROM applications LIMIT 1; ROLLBACK;", succeeds=False)
sql("BEGIN; UPDATE internships SET end_date=start_date-1; ROLLBACK;", succeeds=False)
sql("BEGIN; INSERT INTO cv_profiles(student_id) VALUES(-1); ROLLBACK;", succeeds=False)
sql("BEGIN; UPDATE user_accounts SET role='ADMIN'; ROLLBACK;", succeeds=False)
sql("BEGIN; INSERT INTO recommendation_runs(student_id,cv_revision,catalog_fingerprint,provider,model) SELECT id,1,'test','test','test' FROM students; INSERT INTO recommendation_items(run_id,internship_id,score,explanation) SELECT r.id,i.id,1.1,'invalid' FROM recommendation_runs r CROSS JOIN internships i LIMIT 1; ROLLBACK;", succeeds=False)
print('PASS: backend, Angular proxy, both rendered JSP portals, expanded catalog/CV/photo/application data, retained diaries/evaluations, six constraint checks and no custom database logic.')
