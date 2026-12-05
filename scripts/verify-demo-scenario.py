#!/usr/bin/env python3
"""Verify the populated local scenario, private CV photos and the usable import CSV."""
import csv
import hashlib
import http.cookiejar
import json
from pathlib import Path
import subprocess
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parent.parent
BASE = 'http://localhost:8080'
PASSWORD = 'InternHub123!'
HEADER = ['username', 'password', 'indexNumber', 'firstName', 'lastName', 'email']


class Client:
    def __init__(self):
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.headers = {}

    def request(self, path, method='GET', data=None, headers=None, raw=False):
        headers = dict(headers or {})
        if isinstance(data, dict):
            data = json.dumps(data).encode('utf-8')
            headers['Content-Type'] = 'application/json'
        req = urllib.request.Request(BASE + path, data=data, method=method, headers=headers)
        try:
            response = self.opener.open(req, timeout=20)
        except urllib.error.HTTPError as error:
            response = error
        self.headers = response.headers
        content = response.read()
        return response.status, content if raw else (json.loads(content) if content else None)

    def token(self):
        code, value = self.request('/api/auth/csrf')
        assert code == 200
        return {value['headerName']: value['token']}

    def mutate(self, path, method, data):
        return self.request(path, method, data, self.token())

    def login(self, username, role, password=PASSWORD):
        code, _ = self.mutate('/api/auth/login', 'POST', {'username': username, 'password': password, 'role': role})
        assert code == 200, username + ' could not sign in'


def pages(client, path):
    result = []
    page = 0
    while True:
        code, data = client.request(path + '?page=' + str(page) + '&size=50')
        assert code == 200, (path, code)
        result.extend(data['items'])
        page += 1
        if page >= data['totalPages']:
            return result


def database_snapshot():
    query = 'SELECT json_build_array((SELECT count(*) FROM user_accounts),(SELECT count(*) FROM companies),(SELECT count(*) FROM students),(SELECT count(*) FROM internships),(SELECT count(*) FROM applications),(SELECT count(*) FROM cv_profiles WHERE photo IS NOT NULL));'
    result = subprocess.run(['docker', 'compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub',
                             '-d', 'internhub', '-v', 'ON_ERROR_STOP=1', '-At'],
                            input=query, text=True, capture_output=True, check=True, cwd=ROOT)
    return json.loads(result.stdout)


def main():
    manifest = json.loads((ROOT / 'backend/src/main/resources/demo/scenario.json').read_text())
    baseline = database_snapshot()
    assert baseline[:4] == [17, 4, 12, 24] and baseline[5] == 12, baseline
    faculty = Client()
    faculty.login('faculty.demo', 'FACULTY')
    companies = pages(faculty, '/api/faculty/companies')
    assert len(companies) == 4 and all(company['active'] for company in companies)
    assert {company['username'] for company in companies} == {company['username'] for company in manifest['companies']}
    with (ROOT / 'docs/examples/students.csv').open(encoding='utf-8-sig', newline='') as source:
        seeded_rows = list(csv.DictReader(source))
    seeded = {row['username']: row for row in seeded_rows}
    assert len(seeded) == 11
    for student in manifest['students']:
        if student['username'] == 'student.demo':
            continue
        row = seeded[student['username']]
        assert all(row[field] == student[field] for field in ('username', 'indexNumber', 'firstName', 'lastName', 'email'))
        assert row['password'] == PASSWORD
    photo_hashes = {name: hashlib.sha256((ROOT / 'backend/src/main/resources/demo/photos' / (name + '.jpg')).read_bytes()).hexdigest()
                    for name in ('female', 'male')}
    students = {}
    for student in manifest['students']:
        client = Client()
        client.login(student['username'], 'STUDENT')
        code, cv = client.request('/api/student/cv')
        assert code == 200 and cv['hasPhoto'] and cv['revision'] > 0
        assert cv['education'] and cv['skills'] and cv['interests'], student['username'] + ' has an incomplete CV'
        code, photo = client.request('/api/student/cv/photo', raw=True)
        assert code == 200 and client.headers.get_content_type() == 'image/jpeg'
        assert hashlib.sha256(photo).hexdigest() == photo_hashes[student['photo']], student['username']
        assert 'no-store' in client.headers.get('Cache-Control', '')
        students[cv['studentId']] = (student, client)
    assert len(students) == 12
    photo_counts = {name: sum(student['photo'] == name for student in manifest['students']) for name in photo_hashes}
    assert photo_counts == {'female': 6, 'male': 6}, photo_counts

    applicant_counts = []
    statuses = set()
    representative = None
    company_clients = []
    for company in manifest['companies']:
        client = Client()
        client.login(company['username'], 'COMPANY')
        company_clients.append(client)
        internships = pages(client, '/api/company/internships')
        assert len(internships) == 6, company['username']
        for internship in internships:
            candidates = pages(client, '/api/company/internships/' + str(internship['id']) + '/candidates')
            assert 0 <= len(candidates) <= 3
            applicant_counts.append(len(candidates))
            for candidate in candidates:
                assert candidate['hasCv'] and candidate['studentId'] in students
                statuses.add(candidate['status'])
                if representative is None:
                    representative = (client, candidate)
    assert len(applicant_counts) == 24 and set(applicant_counts) == {0, 1, 2, 3}, applicant_counts
    assert statuses == {'PENDING', 'ACCEPTED', 'REJECTED'}, statuses
    owner, candidate = representative
    cv_path = '/api/company/applications/' + str(candidate['applicationId']) + '/cv'
    code, cv = owner.request(cv_path)
    assert code == 200 and cv['studentId'] == candidate['studentId'] and cv['hasPhoto']
    code, photo = owner.request(cv_path + '/photo', raw=True)
    assert code == 200 and hashlib.sha256(photo).hexdigest() == photo_hashes[students[candidate['studentId']][0]['photo']]
    code, pdf = owner.request(cv_path + '.pdf', raw=True)
    assert code == 200 and pdf.startswith(b'%PDF-')
    foreign = next(client for client in company_clients if client is not owner)
    assert foreign.request(cv_path)[0] == 404
    assert Client().request('/api/student/cv/photo')[0] == 401
    print('PASS: four active companies with six internships each, all 0–3 applicant counts/statuses, 12 structured CVs and the correct six female/six male photos; authorized company photo/PDF and foreign access rejection.')

    # This additional CSV is intentionally not seeded and can be uploaded through the faculty UI.
    import_path = ROOT / 'docs/examples/students-import.csv'
    with import_path.open(encoding='utf-8-sig', newline='') as source:
        reader = csv.DictReader(source)
        assert reader.fieldnames == HEADER
        imported_rows = list(reader)
    assert len(imported_rows) == 3
    names = {row['username'] for row in imported_rows}
    assert len(names) == 3
    existing = pages(faculty, '/api/faculty/students')
    assert not names.intersection(student['username'] for student in existing), 'The import-only CSV has already been loaded; use a fresh demonstration database for this check.'
    expected = {row['username']: row for row in imported_rows}
    started = False
    try:
        boundary = 'DemoImport' + uuid.uuid4().hex
        body = (('--' + boundary + '\r\nContent-Disposition: form-data; name="file"; filename="students-import.csv"\r\nContent-Type: text/csv\r\n\r\n').encode()
                + import_path.read_bytes() + ('\r\n--' + boundary + '--\r\n').encode())
        started = True
        code, result = faculty.request('/api/faculty/students/import', 'POST', body,
                                       {**faculty.token(), 'Content-Type': 'multipart/form-data; boundary=' + boundary})
        assert code == 200 and result['imported'] == 3 and result['errors'] == []
        created = [student for student in pages(faculty, '/api/faculty/students') if student['username'] in names]
        assert len(created) == 3
        for student in created:
            assert all(student[field] == expected[student['username']][field] for field in ('firstName', 'lastName', 'indexNumber', 'email'))
            account = Client()
            account.login(student['username'], 'STUDENT', expected[student['username']]['password'])
    finally:
        if started:
            # Every name was absent before the import, so only this invocation's rows are removed.
            for student in pages(faculty, '/api/faculty/students'):
                if student['username'] in names:
                    assert faculty.mutate('/api/faculty/students/' + str(student['id']), 'DELETE', None)[0] == 204
    assert database_snapshot() == baseline, 'The import verification changed the demonstration baseline'
    print('PASS: the separate three-student CSV imports with UTF-8 names and working accounts; test imports are removed through the faculty API and baseline data is retained.')


if __name__ == '__main__':
    main()
