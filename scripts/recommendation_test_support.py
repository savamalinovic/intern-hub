"""Local-only recommendation verification helpers; all model replies here are test fixtures."""
import contextlib
import http.cookiejar
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import socket
import subprocess
import threading
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parent.parent
PASSWORD = 'RecommendationTest123!'
DEMO_MODEL = 'internhub-demo-fixture'
DEMO_SCORES = {
    'Praksa za razvoj Angular interfejsa': (0.96, 'Angular, TypeScript i CSS iz CV-a odgovaraju radu na obrascima i tabelama.'),
    'Praksa za dizajn korisničkog interfejsa': (0.85, 'Interesovanje za pristupačne interfejse i znanje CSS-a odgovaraju radu na obrascima.'),
    'Praksa za razvoj veb-prodavnica': (0.77, 'Iskustvo sa veb-obrascima i znanje CSS-a mogu pomoći pri izradi prodajnih stranica.'),
    'Praksa za ručno testiranje aplikacija': (0.65, 'Rad na veb-obrascima pruža osnovu za provjeru korisničkih tokova.'),
    'Praksa za React aplikacije': (0.58, 'Iskustvo u izradi veb-interfejsa je primjenjivo, ali CV ne navodi React.'),
}


class Client:
    def __init__(self, base='http://localhost:8080'):
        self.base = base
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.headers = {}

    def request(self, path, method='GET', data=None, headers=None):
        headers = dict(headers or {})
        if isinstance(data, dict):
            data = json.dumps(data).encode()
            headers['Content-Type'] = 'application/json'
        try:
            response = self.opener.open(urllib.request.Request(self.base + path, data=data, headers=headers, method=method), timeout=35)
        except urllib.error.HTTPError as error:
            response = error
        self.headers = response.headers
        body = response.read()
        return response.status, json.loads(body) if body else None

    def token(self):
        code, body = self.request('/api/auth/csrf')
        assert code == 200
        return {body['headerName']: body['token']}

    def mutate(self, path, method='POST', data=None):
        return self.request(path, method, data, self.token())

    def login(self, username, role, password=PASSWORD):
        return self.mutate('/api/auth/login', 'POST', {'username': username, 'password': password, 'role': role})[0]


def sql(statement):
    return subprocess.run(['docker', 'compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub', '-d', 'internhub',
                           '-v', 'ON_ERROR_STOP=1', '-At'], input=statement, text=True, capture_output=True, check=True, cwd=ROOT).stdout.strip()


def cleanup(prefix):
    accounts = f"SELECT id FROM user_accounts WHERE LEFT(username,{len(prefix)})='{prefix}'"
    students = 'SELECT id FROM students WHERE account_id IN (' + accounts + ')'
    companies = 'SELECT id FROM companies WHERE account_id IN (' + accounts + ')'
    sql('BEGIN; DELETE FROM recommendation_runs WHERE student_id IN (' + students + '); '
        'DELETE FROM applications WHERE student_id IN (' + students + '); DELETE FROM cv_profiles WHERE student_id IN (' + students + '); '
        'DELETE FROM students WHERE account_id IN (' + accounts + '); DELETE FROM internships WHERE company_id IN (' + companies + '); '
        'DELETE FROM companies WHERE account_id IN (' + accounts + '); DELETE FROM user_accounts WHERE id IN (' + accounts + '); '
        f"DELETE FROM technologies WHERE LEFT(name,{len(prefix)})='{prefix}' AND NOT EXISTS(SELECT 1 FROM internship_technologies WHERE technology_id=technologies.id); "
        f"DELETE FROM skills WHERE LEFT(name,{len(prefix)})='{prefix}' AND NOT EXISTS(SELECT 1 FROM cv_skills WHERE skill_id=skills.id); COMMIT;")


class FixtureModel:
    def __init__(self):
        self.lock = threading.Lock()
        self.mode = 'valid'
        self.scores = {}
        self.requests = []
        self.entered = threading.Event()
        self.release = threading.Event()
        self.fail_after = None
        self.retry_after = 120
        self.backend_port = None
        self.backend_pid = None

    def reset(self, mode='valid', scores=None, fail_after=None):
        with self.lock:
            self.mode = mode
            if scores is not None:
                self.scores = {str(key): value for key, value in scores.items()}
            self.requests.clear()
            self.fail_after = fail_after
            self.entered.clear()
            self.release.clear()

    @staticmethod
    def result(item, scores, demo):
        if demo:
            score, explanation = DEMO_SCORES.get(item['title'], (0.10, 'Oglas se slabije podudara sa primjerom CV-a.'))
        else:
            score = scores.get(str(item['id']), 0.1)
            explanation = 'AI fixture fit for software skills. <script>literal text</script>'
        return {'internshipId': item['id'], 'score': score, 'explanation': explanation}

    def handler(self):
        state = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def send_json(self, code, body, headers=None):
                encoded = json.dumps(body).encode()
                self.send_response(code)
                self.send_header('Content-Type', 'application/json')
                self.send_header('Content-Length', str(len(encoded)))
                for name, value in (headers or {}).items():
                    self.send_header(name, value)
                self.end_headers()
                try:
                    self.wfile.write(encoded)
                except (BrokenPipeError, ConnectionResetError):
                    pass

            def do_GET(self):
                if self.path != '/control':
                    self.send_json(404, {})
                    return
                with state.lock:
                    self.send_json(200, {'fixture': True, 'requests': len(state.requests),
                                         'backendPort': state.backend_port, 'backendPid': state.backend_pid})

            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', '0'))))
                if self.path == '/control':
                    state.reset(body.get('mode', 'valid'), body.get('scores'), body.get('failAfter'))
                    state.retry_after = body.get('retryAfter', 120)
                    self.send_json(200, {'ready': True})
                    return
                with state.lock:
                    state.requests.append(body)
                    mode = state.mode
                    if state.fail_after is not None and len(state.requests) > state.fail_after:
                        mode = 'malformed'
                    scores = dict(state.scores)
                state.entered.set()
                if mode == 'paused':
                    state.release.wait(10)
                if mode == 'slow':
                    time.sleep(4)
                if mode == 'rate':
                    self.send_json(429, {'error': 'PRIVATE_UPSTREAM_DIAGNOSTIC'}, {'Retry-After': str(state.retry_after)})
                    return
                if mode == 'auth':
                    self.send_json(401, {'error': 'PRIVATE_UPSTREAM_DIAGNOSTIC'})
                    return
                messages = body.get('messages', [])
                data = json.loads(next(message['content'] for message in reversed(messages) if message.get('role') == 'user'))
                items = [state.result(item, scores, body.get('model') == DEMO_MODEL)
                         for item in data['internships']]
                if mode == 'missing':
                    items = items[1:]
                if mode == 'duplicate' and items:
                    items.append(items[0])
                if mode == 'foreign':
                    items.append({'internshipId': 9223372036854775806, 'score': 0.9, 'explanation': 'Unexpected internship'})
                if mode == 'range' and items:
                    items[0]['score'] = 1.1
                content = json.dumps({'items': items})
                if mode == 'malformed':
                    content = 'PRIVATE_UPSTREAM_DIAGNOSTIC invalid JSON'
                if mode == 'large':
                    content = 'x' * 20000
                if self.path.endswith('/api/chat'):
                    response = {'message': {'role': 'assistant', 'content': content}, 'done': True, 'done_reason': 'stop'}
                else:
                    response = {'choices': [{'finish_reason': 'stop', 'message': {'role': 'assistant', 'content': content}}]}
                self.send_json(200, response)

        return Handler


@contextlib.contextmanager
def model_server(port=0):
    state = FixtureModel()
    server = ThreadingHTTPServer(('127.0.0.1', port), state.handler())
    server.daemon_threads = True
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        yield state, server.server_address[1]
    finally:
        state.release.set()
        server.shutdown()
        server.server_close()
        thread.join(timeout=3)


@contextlib.contextmanager
def verification_backend(model_port, port=0, state=None, model='test-model'):
    if not port:
        with socket.socket() as listener:
            listener.bind(('127.0.0.1', 0))
            port = listener.getsockname()[1]
    marker = 'internhub-recommendations-' + uuid.uuid4().hex[:10]
    log_path = Path('/tmp') / (marker + '.log')
    with log_path.open('w') as log:
        command = ['java', '-jar', 'backend/target/internhub-backend.jar',
                   '--server.address=127.0.0.1', '--server.port=' + str(port), '--spring.config.import=', '--spring.profiles.active=dev',
                   '--debug=false', '--logging.level.root=WARN', '--internhub.ai.enabled=true', '--internhub.ai.provider=groq',
                   '--internhub.ai.base-url=http://127.0.0.1:' + str(model_port) + '/openai/v1',
                   '--internhub.ai.api-key=local-test-key', '--internhub.ai.model=' + model, '--internhub.ai.timeout-seconds=2',
                   '--internhub.ai.connect-timeout-seconds=1', '--internhub.ai.total-timeout-seconds=8', '--internhub.ai.max-retries=0',
                   '--internhub.ai.max-response-bytes=8192', '--internhub.ai.max-batch-internships=4']
        process = subprocess.Popen(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        try:
            for _ in range(60):
                if process.poll() is not None:
                    raise AssertionError('Verification backend failed; inspect ' + str(log_path))
                try:
                    with urllib.request.urlopen('http://127.0.0.1:' + str(port) + '/api/system/status', timeout=1) as response:
                        if response.status == 200:
                            break
                except (OSError, TimeoutError):
                    time.sleep(.5)
            else:
                raise AssertionError('Verification backend startup timed out; inspect ' + str(log_path))
            if state is not None:
                state.backend_port = port
                state.backend_pid = process.pid
            yield 'http://127.0.0.1:' + str(port)
        finally:
            process.terminate()
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


if __name__ == '__main__':
    import argparse
    import signal
    def stop(signum, frame):
        raise KeyboardInterrupt
    signal.signal(signal.SIGTERM, stop)
    parser = argparse.ArgumentParser(description='Run a local fixture model, optionally with a verification backend.')
    parser.add_argument('--model-port', type=int, default=18765)
    parser.add_argument('--backend-port', type=int)
    parser.add_argument('--demo', action='store_true', help='Use scripted scores for the seeded student.milica CV.')
    arguments = parser.parse_args()
    if arguments.demo and not arguments.backend_port:
        parser.error('--demo requires --backend-port')
    try:
        with model_server(arguments.model_port) as (state, model_port):
            if arguments.backend_port:
                model = DEMO_MODEL if arguments.demo else 'test-model'
                with verification_backend(model_port, arguments.backend_port, state, model):
                    print('Local fixture model and verification backend ready.', flush=True)
                    threading.Event().wait()
            else:
                print('Local fixture model ready.', flush=True)
                threading.Event().wait()
    except KeyboardInterrupt:
        pass
