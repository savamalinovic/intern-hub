/** Real diary/evaluation/password forms with temporary local demonstration records. */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
const { chromium, request } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const prefix = 'utr' + randomUUID().replaceAll('-', '').slice(0, 12);
const password = 'TrackingTest123!';
const replacement = 'TrackingReplacement456!';
const apiBase = 'http://localhost:8080';
const studentBase = 'http://localhost:4200';
const companyBase = 'http://localhost:8081/company';
const facultyBase = 'http://localhost:8081/faculty';
const faculty = await request.newContext({ baseURL: apiBase });
const company = await request.newContext({ baseURL: apiBase });
const student = await request.newContext({ baseURL: apiBase });
const browser = await chromium.launch({ headless: true, channel: 'chromium' });
const errors = [];
async function mutate(client, path, method, data) {
  const csrf = await (await client.get('/api/auth/csrf')).json();
  return client.fetch(path, { method, data, headers: { [csrf.headerName]: csrf.token } });
}
async function loginApi(client, username, role, pass = password) {
  assert.equal((await mutate(client, '/api/auth/login', 'POST', { username, password: pass, role })).status(), 200);
}
async function loginPage(page, base, username, pass = password) {
  await page.goto(base + '/login');
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(pass);
  await page.getByRole('button', { name: 'Prijava', exact: true }).click();
  await page.waitForURL(base === studentBase ? /\/dashboard$/ : /\/home$/);
}
async function checkPage(page) {
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Mobile overflow: ' + page.url());
  assert.equal(await page.evaluate(() => window.untrustedExecuted), undefined);
}
async function screenshot(page, name) {
  if (!process.env.SCREENSHOT_DIR) return;
  mkdirSync(process.env.SCREENSHOT_DIR, { recursive: true });
  await page.screenshot({ path: process.env.SCREENSHOT_DIR + '/' + name + '.png', fullPage: true });
}
function cleanup() {
  const accounts = "SELECT id FROM user_accounts WHERE LEFT(username," + prefix.length + ")='" + prefix + "'";
  const students = 'SELECT id FROM students WHERE account_id IN (' + accounts + ')';
  const applications = 'SELECT id FROM applications WHERE student_id IN (' + students + ')';
  const companies = 'SELECT id FROM companies WHERE account_id IN (' + accounts + ')';
  const statement = 'BEGIN; DELETE FROM weekly_entries WHERE application_id IN (' + applications + '); DELETE FROM company_evaluations WHERE application_id IN (' + applications + '); DELETE FROM faculty_evaluations WHERE application_id IN (' + applications + '); DELETE FROM applications WHERE id IN (' + applications + '); DELETE FROM students WHERE account_id IN (' + accounts + '); DELETE FROM internships WHERE company_id IN (' + companies + '); DELETE FROM companies WHERE account_id IN (' + accounts + '); DELETE FROM user_accounts WHERE id IN (' + accounts + '); DELETE FROM technologies WHERE LEFT(name,' + prefix.length + ")='" + prefix + "' AND NOT EXISTS(SELECT 1 FROM internship_technologies WHERE technology_id=technologies.id); COMMIT;";
  execFileSync('docker', ['compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub', '-d', 'internhub', '-v', 'ON_ERROR_STOP=1'], { input: statement, stdio: ['pipe', 'ignore', 'pipe'] });
}
try {
  await loginApi(faculty, 'faculty.demo', 'FACULTY', 'InternHub123!');
  assert.equal((await mutate(faculty, '/api/faculty/companies', 'POST', { username: prefix + 'c', password, name: prefix + ' Company', email: prefix + 'c@example.test', active: true })).status(), 201);
  assert.equal((await mutate(faculty, '/api/faculty/students', 'POST', { username: prefix + 's', password, indexNumber: prefix, firstName: 'Browser', lastName: 'Diary', email: prefix + 's@example.test' })).status(), 201);
  await loginApi(company, prefix + 'c', 'COMPANY');
  await loginApi(student, prefix + 's', 'STUDENT');
  const monday = new Date(Date.UTC(2090, 0, 2));
  while (monday.getUTCDay() !== 1) monday.setUTCDate(monday.getUTCDate() + 1);
  const week = offset => new Date(monday.getTime() + offset * 7 * 86400000).toISOString().slice(0, 10);
  const title = prefix + ' Software practice';
  const result = await mutate(company, '/api/company/internships', 'POST', { title, description: 'Weekly software practice', requirements: '', startDate: week(0), endDate: week(16), status: 'PUBLISHED', technologies: [prefix + ' Java'] });
  assert.equal(result.status(), 201);
  const internship = await result.json();
  const applied = await mutate(student, '/api/student/internships/' + internship.id + '/applications', 'POST', {});
  assert.equal(applied.status(), 201);
  const application = await applied.json();
  assert.equal((await mutate(company, '/api/company/applications/' + application.id + '/decision', 'POST', { status: 'ACCEPTED' })).status(), 200);
  const apiRoot = '/api/student/practices/' + application.id;
  for (let index = 1; index <= 11; index++)
    assert.equal((await mutate(student, apiRoot + '/entries/' + week(index), 'PUT', { activities: 'Fixture activity week ' + index, revision: 0 })).status(), 200);
  const studentContext = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await studentContext.newPage();
  page.on('pageerror', error => errors.push(error.message));
  await loginPage(page, studentBase, prefix + 's');
  await page.getByRole('link', { name: 'Moje prakse', exact: true }).first().click();
  await page.getByLabel('Pretraga po nazivu').fill(prefix);
  await page.getByRole('button', { name: 'Pretraži', exact: true }).click();
  await page.getByText('Broj praksi: 1', { exact: true }).waitFor();
  await page.getByRole('link', { name: 'Otvori dnevnik za ' + title, exact: true }).click();
  await page.getByRole('heading', { name: title, exact: true }).waitFor();
  await page.getByRole('heading', { name: 'Dnevnik rada', exact: true }).waitFor();
  await page.getByText('Broj unosa: 11', { exact: true }).waitFor();
  await page.getByRole('button', { name: 'Sljedeća', exact: true }).click();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  await page.reload();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  await page.getByRole('button', { name: 'Prethodna', exact: true }).click();
  const activities = 'First week ČĆŽŠĐ <script>window.untrustedExecuted=true</script>';
  const tuesday = new Date(monday.getTime() + 86400000).toISOString().slice(0, 10);
  await page.getByLabel('Početak sedmice', { exact: true }).fill(tuesday);
  await page.getByLabel('Aktivnosti', { exact: true }).fill(activities);
  await page.getByRole('button', { name: 'Sačuvaj unos', exact: true }).click();
  await page.locator('.field-error').filter({ hasText: 'ponedjeljak' }).waitFor();
  await page.getByLabel('Početak sedmice', { exact: true }).fill(week(0));
  await page.getByRole('button', { name: 'Sačuvaj unos', exact: true }).click();
  await page.getByText('Unos je sačuvan.', { exact: true }).waitFor();
  await page.getByLabel('Pretraga aktivnosti').fill('First week');
  await page.getByRole('button', { name: 'Pretraži unose', exact: true }).click();
  await page.getByText('Broj unosa: 1', { exact: true }).waitFor();
  await page.reload();
  await page.getByRole('button', { name: 'Uredi unos za ' + week(0), exact: true }).click();
  const stale = await studentContext.newPage();
  await stale.goto(page.url());
  await stale.getByRole('button', { name: 'Uredi unos za ' + week(0), exact: true }).click();
  await stale.getByLabel('Aktivnosti', { exact: true }).fill('Unsaved stale draft');
  await page.getByLabel('Aktivnosti', { exact: true }).fill(activities + ' updated');
  await page.getByRole('button', { name: 'Sačuvaj unos', exact: true }).click();
  await page.getByText('Unos je sačuvan.', { exact: true }).waitFor();
  const [conflict] = await Promise.all([
    stale.waitForResponse(response => response.request().method() === 'PUT' && response.url().includes('/entries/' + week(0))),
    stale.getByRole('button', { name: 'Sačuvaj unos', exact: true }).click()
  ]);
  assert.equal(conflict.status(), 409);
  assert.equal(await stale.getByLabel('Aktivnosti', { exact: true }).inputValue(), 'Unsaved stale draft');
  await stale.getByRole('button', { name: 'Učitaj posljednji unos', exact: true }).click();
  await stale.getByText('Učitan je posljednji sačuvani unos.', { exact: true }).waitFor();
  assert.equal(await stale.getByLabel('Aktivnosti', { exact: true }).inputValue(), activities + ' updated');
  await checkPage(page);
  await screenshot(page, 'student-diary');

  const companyContext = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const companyPage = await companyContext.newPage();
  companyPage.on('pageerror', error => errors.push(error.message));
  await loginPage(companyPage, companyBase, prefix + 'c');
  await companyPage.getByRole('link', { name: 'Prakse', exact: true }).first().click();
  await companyPage.locator('tr').filter({ hasText: title }).getByRole('link', { name: 'Pregled dnevnika', exact: true }).click();
  await companyPage.getByRole('heading', { name: title, exact: true }).waitFor();
  await companyPage.getByRole('link', { name: 'Sljedeći unosi', exact: true }).click();
  await companyPage.getByText(activities + ' updated', { exact: true }).waitFor();
  const staleEvaluation = await companyContext.newPage();
  await staleEvaluation.goto(companyPage.url());
  await staleEvaluation.getByLabel('Komentar', { exact: true }).fill('Preserved company draft');
  await companyPage.getByLabel('Komentar', { exact: true }).fill('Company feedback <script>window.untrustedExecuted=true</script>');
  await companyPage.getByLabel('Ocjena (neobavezno)', { exact: true }).fill('8');
  await companyPage.getByRole('button', { name: 'Sačuvaj ocjenu', exact: true }).click();
  await companyPage.getByText('Ocjena je sačuvana.', { exact: true }).waitFor();
  const [evaluationConflict] = await Promise.all([
    staleEvaluation.waitForResponse(response => response.request().method() === 'POST' && response.url().endsWith('/practices/evaluation')),
    staleEvaluation.getByRole('button', { name: 'Sačuvaj ocjenu', exact: true }).click()
  ]);
  assert.equal(evaluationConflict.status(), 409);
  assert.equal(await staleEvaluation.getByLabel('Komentar', { exact: true }).inputValue(), 'Preserved company draft');
  await staleEvaluation.getByRole('link', { name: 'Učitaj posljednju ocjenu', exact: true }).click();
  assert.equal((await companyContext.request.post(companyBase + '/practices/evaluation', { form: { id: String(application.id), revision: '1', feedback: 'No CSRF' } })).status(), 403);
  assert.equal(await companyPage.locator('input[type=search]').count(), 0);
  await checkPage(companyPage);
  await screenshot(companyPage, 'company-evaluation');

  const facultyContext = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const facultyPage = await facultyContext.newPage();
  facultyPage.on('pageerror', error => errors.push(error.message));
  await loginPage(facultyPage, facultyBase, 'faculty.demo', 'InternHub123!');
  await facultyPage.getByRole('link', { name: 'Prakse', exact: true }).first().click();
  await facultyPage.locator('tr').filter({ hasText: title }).getByRole('link', { name: 'Pregled dnevnika', exact: true }).click();
  await facultyPage.getByText('Company feedback <script>window.untrustedExecuted=true</script>', { exact: true }).waitFor();
  await facultyPage.getByLabel('Komentar (neobavezno)', { exact: true }).fill('Faculty assessment');
  await facultyPage.getByLabel('Ocjena', { exact: true }).fill('9');
  await facultyPage.getByRole('button', { name: 'Sačuvaj ocjenu', exact: true }).click();
  await facultyPage.getByText('Ocjena je sačuvana.', { exact: true }).waitFor();
  assert.equal((await facultyContext.request.post(facultyBase + '/practices/evaluation', { form: { id: String(application.id), revision: '1', grade: '10' } })).status(), 403);
  assert.equal(await facultyPage.locator('input[type=search]').count(), 0);
  await checkPage(facultyPage);
  await screenshot(facultyPage, 'faculty-evaluation');
  await page.getByRole('button', { name: 'Osvježi komentare', exact: true }).click();
  await page.locator('.evaluation-card').filter({ hasText: 'Komentar kompanije' }).getByText('Ocjena: 8', { exact: true }).waitFor();
  await page.locator('.evaluation-card').filter({ hasText: 'Ocjena fakulteta' }).getByText('Ocjena: 9', { exact: true }).waitFor();
  await page.getByLabel('Potvrdi brisanje', { exact: true }).check();
  await page.getByRole('button', { name: 'Obriši unos', exact: true }).click();
  await page.getByText('Unos je obrisan.', { exact: true }).waitFor();
  await checkPage(page);

  const otherCompanyContext = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const otherCompanyPage = await otherCompanyContext.newPage();
  await loginPage(otherCompanyPage, companyBase, prefix + 'c');
  await companyPage.getByRole('link', { name: 'Promjena lozinke', exact: true }).click();
  assert.equal((await companyContext.request.post(companyBase + '/password', { form: { currentPassword: password, newPassword: replacement, confirmPassword: replacement } })).status(), 403);
  await companyPage.getByLabel('Trenutna lozinka', { exact: true }).fill('incorrect');
  await companyPage.getByLabel('Nova lozinka', { exact: true }).fill(replacement);
  await companyPage.getByLabel('Potvrda nove lozinke', { exact: true }).fill(replacement);
  await companyPage.getByRole('button', { name: 'Promjena lozinke', exact: true }).click();
  await companyPage.getByRole('alert').waitFor();
  assert.equal(await companyPage.getByLabel('Trenutna lozinka', { exact: true }).inputValue(), '');
  assert.equal(await companyPage.getByLabel('Nova lozinka', { exact: true }).inputValue(), '');
  await companyPage.getByLabel('Trenutna lozinka', { exact: true }).fill(password);
  await companyPage.getByLabel('Nova lozinka', { exact: true }).fill(' ');
  await companyPage.getByLabel('Potvrda nove lozinke', { exact: true }).fill(' ');
  assert.equal(await companyPage.locator('#password-form').evaluate(form => form.checkValidity()), false);
  await companyPage.getByLabel('Nova lozinka', { exact: true }).fill(replacement);
  await companyPage.getByLabel('Potvrda nove lozinke', { exact: true }).fill('mismatch');
  assert.equal(await companyPage.locator('#password-form').evaluate(form => form.checkValidity()), false);
  await companyPage.getByLabel('Potvrda nove lozinke', { exact: true }).fill(replacement);
  await checkPage(companyPage);
  await screenshot(companyPage, 'company-password');
  await companyPage.getByRole('button', { name: 'Promjena lozinke', exact: true }).click();
  await companyPage.waitForURL(/\/login\?passwordChanged=1$/);
  await otherCompanyPage.goto(companyBase + '/home');
  await otherCompanyPage.waitForURL(/\/login$/);
  await loginPage(companyPage, companyBase, prefix + 'c', replacement);
  await page.getByRole('link', { name: 'Nazad na moje prakse', exact: true }).click();
  await page.getByText('Broj praksi: 1', { exact: true }).waitFor();
  assert.equal(new URL(page.url()).searchParams.get('q'), prefix);
  assert.deepEqual(errors, []);
  console.log('PASS: diary search/pagination/create/edit/delete and stale drafts, company/faculty evaluation forms and conflicts, student feedback, portal CSRF, escaped text, password confirmation/change/session revocation and mobile layouts.');
} finally {
  await browser.close();
  await Promise.all([faculty.dispose(), company.dispose(), student.dispose()]);
  cleanup();
}
