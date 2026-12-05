/** Browser recommendation checks require the explicit local fixture backend on port 8080. */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
const { chromium, request } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const prefix = 'urc' + randomUUID().replaceAll('-', '').slice(0, 12);
const password = 'RecommendationTest123!';
const backend = 'http://localhost:8080';
const studentBase = 'http://localhost:4200';
const control = await request.newContext({ baseURL: 'http://127.0.0.1:18765' });
const fixture = await (await control.get('/control')).json();
assert(fixture.fixture && fixture.backendPort === 8080 && Number.isInteger(fixture.backendPid), 'Run recommendation_test_support.py --backend-port 8080 first');
const processArguments = execFileSync('ps', ['-p', String(fixture.backendPid), '-o', 'args='], { encoding: 'utf8' });
assert(processArguments.includes('--internhub.ai.base-url=http://127.0.0.1:18765/openai/v1')
  && processArguments.includes('--internhub.ai.api-key=local-test-key') && processArguments.includes('--internhub.ai.model=test-model'),
  'Refusing to run against an actual provider configuration');
const faculty = await request.newContext({ baseURL: backend });
const company = await request.newContext({ baseURL: backend });
const student = await request.newContext({ baseURL: backend });
const browser = await chromium.launch({ headless: true, channel: 'chromium' });
const errors = [];
async function mutate(client, path, method, data) {
  const csrf = await (await client.get('/api/auth/csrf')).json();
  return client.fetch(path, { method, data, headers: { [csrf.headerName]: csrf.token } });
}
async function login(client, username, role, pass = password) {
  assert.equal((await mutate(client, '/api/auth/login', 'POST', { username, password: pass, role })).status(), 200);
}
async function mode(mode, scores, retryAfter) {
  assert.equal((await control.post('/control', { data: { mode, scores, retryAfter } })).status(), 200);
}
async function noOverflow(page) {
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Page overflows mobile viewport');
  assert.equal(await page.evaluate(() => window.untrustedExecuted), undefined);
}
function cleanup() {
  const accounts = "SELECT id FROM user_accounts WHERE LEFT(username," + prefix.length + ")='" + prefix + "'";
  const students = 'SELECT id FROM students WHERE account_id IN (' + accounts + ')';
  const companies = 'SELECT id FROM companies WHERE account_id IN (' + accounts + ')';
  const statement = 'BEGIN; DELETE FROM recommendation_runs WHERE student_id IN (' + students + '); DELETE FROM applications WHERE student_id IN (' + students + '); DELETE FROM cv_profiles WHERE student_id IN (' + students + '); DELETE FROM students WHERE account_id IN (' + accounts + '); DELETE FROM internships WHERE company_id IN (' + companies + '); DELETE FROM companies WHERE account_id IN (' + accounts + '); DELETE FROM user_accounts WHERE id IN (' + accounts + '); DELETE FROM technologies WHERE LEFT(name,' + prefix.length + ")='" + prefix + "' AND NOT EXISTS(SELECT 1 FROM internship_technologies WHERE technology_id=technologies.id); COMMIT;";
  execFileSync('docker', ['compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub', '-d', 'internhub', '-v', 'ON_ERROR_STOP=1'],
    { input: statement, stdio: ['pipe', 'ignore', 'pipe'] });
}
try {
  await login(faculty, 'faculty.demo', 'FACULTY', 'InternHub123!');
  assert.equal((await mutate(faculty, '/api/faculty/companies', 'POST', { username: prefix + 'c', password, name: prefix + ' Company', email: prefix + 'c@example.test', active: true })).status(), 201);
  assert.equal((await mutate(faculty, '/api/faculty/students', 'POST', { username: prefix + 's', password, indexNumber: prefix, firstName: 'Browser', lastName: 'Recommendations', email: prefix + 's@example.test' })).status(), 201);
  await login(company, prefix + 'c', 'COMPANY');
  await login(student, prefix + 's', 'STUDENT');
  const internships = [];
  for (let index = 0; index < 8; index++) {
    const response = await mutate(company, '/api/company/internships', 'POST', {
      title: prefix + ' Practice ' + index + (index === 0 ? ' %_ <script>literal</script>' : ''),
      description: 'Build accessible Java services.', requirements: 'Basic SQL', startDate: '2090-01-01', endDate: '2090-03-01',
      status: index === 7 ? 'CLOSED' : 'PUBLISHED', technologies: [prefix + ' Java']
    });
    assert.equal(response.status(), 201);
    internships.push(await response.json());
  }
  const scores = Object.fromEntries(internships.map((item, index) => [item.id, index === 7 ? 1 : .98 - index * .02]));
  await mode('valid', scores);
  const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await context.newPage();
  page.on('pageerror', error => errors.push(error.message));
  await page.goto(studentBase + '/login');
  await page.locator('#username').fill(prefix + 's');
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Prijava', exact: true }).click();
  await page.waitForURL(/\/dashboard$/);
  await page.getByRole('link', { name: 'Preporuke', exact: true }).first().click();
  await page.getByRole('heading', { name: 'Sačuvajte CV za preporuke.', exact: true }).waitFor();
  assert.equal((await (await control.get('/control')).json()).requests, 0);
  let cv = { firstName: 'Browser', lastName: 'Recommendations', email: prefix + 's@example.test', phone: '', address: '',
    summary: 'Java, REST and SQL skills.', education: [], experience: [], skills: [], interests: ['Web systems'], revision: 0 };
  let saved = await mutate(student, '/api/student/cv', 'PUT', cv);
  assert.equal(saved.status(), 200);
  cv.revision = (await saved.json()).revision;
  await page.getByRole('button', { name: 'Osvježi preporuke', exact: true }).click();
  await page.getByText('Broj preporuka: 5', { exact: true }).waitFor();
  assert.equal(await page.locator('.recommendation-card').count(), 3);
  const first = page.getByRole('article', { name: 'Preporuka za ' + internships[0].title, exact: true });
  await first.getByText('98% podudaranja', { exact: true }).waitFor();
  await first.getByText('AI fixture fit for software skills. <script>literal text</script>', { exact: true }).waitFor();
  const generatedCalls = (await (await control.get('/control')).json()).requests;
  assert(generatedCalls > 1, 'Browser fixture did not exercise provider batching');
  await page.getByRole('button', { name: 'Sljedeća', exact: true }).click();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  assert.equal(await page.locator('.recommendation-card').count(), 2);
  await page.reload();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  assert.equal((await (await control.get('/control')).json()).requests, generatedCalls);
  await page.getByLabel('Pretraga po nazivu', { exact: true }).fill('%_');
  await page.getByRole('button', { name: 'Pretraži preporuke', exact: true }).click();
  await page.getByText('Broj preporuka: 1', { exact: true }).waitFor();
  await page.getByRole('link', { name: 'Detalji prakse ' + internships[0].title, exact: true }).click();
  await page.getByRole('heading', { name: internships[0].title, exact: true }).waitFor();
  await page.getByRole('link', { name: 'Nazad na preporuke', exact: true }).click();
  await page.getByText('Broj preporuka: 1', { exact: true }).waitFor();
  assert.equal(new URL(page.url()).searchParams.get('q'), '%_');
  await noOverflow(page);
  if (process.env.SCREENSHOT_DIR) {
    mkdirSync(process.env.SCREENSHOT_DIR, { recursive: true });
    await page.screenshot({ path: process.env.SCREENSHOT_DIR + '/recommendation-cards.png', fullPage: true });
  }
  await page.getByRole('button', { name: 'Osvježi preporuke', exact: true }).click();
  await page.getByText('Preporuke su ažurne.', { exact: true }).waitFor();
  assert.equal((await (await control.get('/control')).json()).requests, generatedCalls);
  await mode('rate', scores, 2);
  saved = await mutate(student, '/api/student/cv', 'PUT', { ...cv, summary: 'Updated Java and SQL skills.' });
  assert.equal(saved.status(), 200);
  cv.revision = (await saved.json()).revision;
  await page.reload();
  await page.getByRole('alert').filter({ hasText: 'ograničenje zahtjeva' }).waitFor();
  assert.equal(await page.getByRole('button', { name: 'Pokušaj ponovo', exact: true }).isDisabled(), true);
  await noOverflow(page);
  if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: process.env.SCREENSHOT_DIR + '/recommendation-rate-limit.png', fullPage: true });
  await mode('valid', scores);
  await page.getByRole('button', { name: 'Pokušaj ponovo', exact: true }).waitFor();
  await page.waitForFunction(() => !Array.from(document.querySelectorAll('button')).find(button => button.textContent.trim() === 'Pokušaj ponovo')?.disabled);
  await page.getByRole('button', { name: 'Pokušaj ponovo', exact: true }).click();
  await page.getByText('Broj preporuka: 1', { exact: true }).waitFor();
  await mode('malformed', scores);
  assert.equal((await mutate(student, '/api/student/cv', 'PUT', { ...cv, summary: 'Third saved CV profile.' })).status(), 200);
  await page.getByRole('button', { name: 'Osvježi preporuke', exact: true }).click();
  await page.getByRole('alert').filter({ hasText: 'ispravan rezultat' }).waitFor();
  assert.equal(await page.locator('.recommendation-card').count(), 0);
  await page.getByRole('alert').getByRole('link', { name: 'Pregled praksi', exact: true }).click();
  await page.getByRole('heading', { name: 'Prakse', exact: true }).waitFor();
  await noOverflow(page);
  assert.deepEqual(errors, []);
  console.log('PASS: saved-CV gate, automatic generation, at-most-five cards, search/pagination/reload/back, cache reuse, safe literal text, quota countdown/retry and malformed-provider recovery at a mobile viewport.');
} finally {
  await browser.close();
  await Promise.all([faculty.dispose(), company.dispose(), student.dispose(), control.dispose()]);
  cleanup();
}
