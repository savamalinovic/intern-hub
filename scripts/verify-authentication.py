#!/usr/bin/env python3
"""Live authentication checks against the local development database and portals."""
import http.cookiejar
import json
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BASE = 'http://localhost:8080'

class Client:
    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    def request(self, path, data=None, headers=None):
        raw = None if data is None else json.dumps(data).encode()
        req = urllib.request.Request(BASE + path, data=raw, headers={'Content-Type':'application/json', **(headers or {})})
        try:
            res = self.opener.open(req, timeout=10)
        except urllib.error.HTTPError as error:
            res = error
        text = res.read().decode()
        return res.status, json.loads(text) if text else None

    def token(self):
        code, body = self.request('/api/auth/csrf')
        assert code == 200, (code, body)
        return {body['headerName']:body['token']}

    def login(self, username, role, password='InternHub123!'):
        return self.request('/api/auth/login', {'username':username,'password':password,'role':role}, self.token())


def set_active(value):
    subprocess.run(['docker','compose','exec','-T','database','psql','-U','internhub','-d','internhub','-v','ON_ERROR_STOP=1','-c',
                    f"UPDATE user_accounts SET active={'true' if value else 'false'} WHERE username='company.demo'"],
                   check=True, cwd=ROOT, stdout=subprocess.DEVNULL)

anon=Client()
assert anon.request('/api/auth/me')[0] == 401
assert anon.request('/api/student/dashboard')[0] == 401
assert anon.request('/api/auth/login', {'username':'student.demo','password':'InternHub123!','role':'STUDENT'})[0] == 403
for user,role in [('student.demo','STUDENT'),('faculty.demo','FACULTY'),('company.demo','COMPANY')]:
    client=Client()
    assert client.login(user,role)[0] == 200, user
    code,me=client.request('/api/auth/me')
    assert code == 200 and me['username']==user and me['role']==role, me
    for target in ['student','faculty','company']:
        assert client.request('/api/'+target+'/dashboard')[0] == (200 if target.upper()==role else 403)
    assert client.request('/api/auth/logout', {})[0] == 403
    assert client.request('/api/auth/logout', {}, client.token())[0] == 204
    assert client.request('/api/auth/me')[0] == 401
for user,role,password in [('student.demo','STUDENT','incorrect'),('missing','STUDENT','incorrect'),
                           ('faculty.demo','STUDENT','InternHub123!')]:
    client=Client()
    assert client.login(user,role,password)[0] == 401, (user,role)
    assert client.request('/api/auth/me')[0] == 401
# An isolated inactive company tests account approval independently of seeded usernames.
faculty=Client()
assert faculty.login('faculty.demo','FACULTY')[0] == 200
inactive_username='auth_inactive_'+uuid.uuid4().hex[:12]
created=False
try:
    code,company=faculty.request('/api/faculty/companies', {
        'username':inactive_username, 'password':'InternHub123!', 'name':'Inactive authentication fixture',
        'email':inactive_username+'@example.test', 'active':False}, faculty.token())
    assert code == 201, code
    created=True
    assert company['active'] is False
    inactive=Client()
    assert inactive.login(inactive_username,'COMPANY')[0] == 401
    assert inactive.request('/api/auth/me')[0] == 401
finally:
    if created:
        # Only this uniquely named fixture has been created; it has no advertisements/history.
        subprocess.run(['docker','compose','exec','-T','database','psql','-U','internhub','-d','internhub',
                        '-v','ON_ERROR_STOP=1','-c',
                        "BEGIN; DELETE FROM companies WHERE account_id IN (SELECT id FROM user_accounts WHERE username='"+inactive_username+"'); DELETE FROM user_accounts WHERE username='"+inactive_username+"'; COMMIT;"],
                       check=True, cwd=ROOT, stdout=subprocess.DEVNULL)

client=Client()
assert client.login('company.demo','COMPANY')[0] == 200
try:
    set_active(False)
    assert client.request('/api/auth/me')[0] == 401
    assert client.request('/api/company/dashboard')[0] == 401
finally:
    set_active(True)
print('PASS: role matrix, invalid credentials, portal mismatch, inactive accounts, session revocation, logout and CSRF.')


def portal_request(client, url, fields=None):
    data = None if fields is None else urllib.parse.urlencode(fields).encode()
    try:
        response = client.opener.open(urllib.request.Request(url, data=data), timeout=10)
    except urllib.error.HTTPError as error:
        response = error
    return response.status, response.read().decode(), response.geturl()


for portal, user in [('faculty','faculty.demo'), ('company','company.demo')]:
    base='http://localhost:8081/'+portal
    client=Client()
    code,body,url=portal_request(client, base+'/home')
    assert code==200 and url.endswith('/login')
    token=re.search(r'name="csrf" value="([^"]+)"',body).group(1)
    assert portal_request(client,base+'/login',{'username':user,'password':'InternHub123!'})[0]==403
    code,body,url=portal_request(client,base+'/login',{'username':user,'password':'InternHub123!','csrf':token})
    assert code==200 and url.endswith('/home') and user in body
    other=Client()
    assert portal_request(other,base+'/home')[2].endswith('/login'), 'Portal identity leaked between browser sessions'
    assert portal_request(client,base+'/logout',{})[0]==403
    token=re.search(r'name="csrf" value="([^"]+)"',body).group(1)
    assert portal_request(client,base+'/logout',{'csrf':token})[2].endswith('/login')
    assert portal_request(client,base+'/home')[2].endswith('/login')
print('PASS: JSP form CSRF, session isolation and protected-page logout.')
