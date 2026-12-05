/** End-to-end applications with temporary local demonstration data. */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
const { chromium, request } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const prefix = 'uap' + randomUUID().replaceAll('-', '').slice(0, 12);
const password = 'ApplicationTest123!';
const studentBase = 'http://localhost:4200';
const companyBase = 'http://localhost:8081/company';
const faculty = await request.newContext({ baseURL: 'http://localhost:8080' });
const company = await request.newContext({ baseURL: 'http://localhost:8080' });
const student = await request.newContext({ baseURL: 'http://localhost:8080' });
const browser = await chromium.launch({ headless: true, channel: 'chromium' });
const errors = [];
async function mutate(client, path, method, data) {
  const csrf = await (await client.get('/api/auth/csrf')).json();
  return client.fetch(path, { method, data, headers: { [csrf.headerName]: csrf.token } });
}
async function loginApi(client, username, role, pass = password) {
  assert.equal((await mutate(client, '/api/auth/login', 'POST', { username, password: pass, role })).status(), 200);
}
async function loginPage(page, base, username) {
  await page.goto(base + '/login');
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Prijava', exact: true }).click();
  await page.waitForURL(base === studentBase ? /\/dashboard$/ : /\/home$/);
}
async function noOverflow(page) {
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Page overflows mobile viewport: ' + page.url());
  assert.equal(await page.evaluate(() => window.untrustedExecuted), undefined);
}
function cleanup() {
  const accounts = "SELECT id FROM user_accounts WHERE LEFT(username," + prefix.length + ")='" + prefix + "'";
  const students = 'SELECT id FROM students WHERE account_id IN (' + accounts + ')';
  const companies = 'SELECT id FROM companies WHERE account_id IN (' + accounts + ')';
  const statement = 'BEGIN; DELETE FROM applications WHERE student_id IN (' + students + '); DELETE FROM cv_profiles WHERE student_id IN (' + students + '); DELETE FROM students WHERE account_id IN (' + accounts + '); DELETE FROM internships WHERE company_id IN (' + companies + '); DELETE FROM companies WHERE account_id IN (' + accounts + '); DELETE FROM user_accounts WHERE id IN (' + accounts + '); DELETE FROM technologies WHERE LEFT(name,' + prefix.length + ")='" + prefix + "' AND NOT EXISTS(SELECT 1 FROM internship_technologies WHERE technology_id=technologies.id); COMMIT;";
  execFileSync('docker', ['compose', 'exec', '-T', 'database', 'psql', '-U', 'internhub', '-d', 'internhub', '-v', 'ON_ERROR_STOP=1'], { input: statement, stdio: ['pipe', 'ignore', 'pipe'] });
}
try {
  await loginApi(faculty, 'faculty.demo', 'FACULTY', 'InternHub123!');
  const companyResponse = await mutate(faculty, '/api/faculty/companies', 'POST', { username: prefix + 'c', password, name: prefix + ' Company', email: prefix + 'c@example.test', active: true });
  assert.equal(companyResponse.status(), 201);
  const companyRecord = await companyResponse.json();
  assert.equal((await mutate(faculty, '/api/faculty/students', 'POST', { username: prefix + 's', password, indexNumber: prefix, firstName: 'Browser', lastName: 'Applicant', email: prefix + 's@example.test' })).status(), 201);
  await loginApi(company, prefix + 'c', 'COMPANY');
  await loginApi(student, prefix + 's', 'STUDENT');
  assert.equal((await mutate(student, '/api/student/cv', 'PUT', { firstName: 'Browser', lastName: 'Applicant', email: prefix + 's@example.test', phone: '', address: '', summary: 'CV for application review', revision: 0, education: [], experience: [], skills: [], interests: [] })).status(), 200);
  const internships = [];
  for (let index = 0; index < 12; index++) {
    const result = await mutate(company, '/api/company/internships', 'POST', {
      title: prefix + ' Practice ' + index + (index === 0 ? ' %_ <script>literal</script>' : ''),
      description: 'Develop accessible software. <script>window.untrustedExecuted=true</script>',
      requirements: 'Basic Java & SQL', startDate: '2090-05-01', endDate: '2090-06-30',
      status: 'PUBLISHED', technologies: [prefix + (index % 2 ? ' Angular' : ' Java')]
    });
    assert.equal(result.status(), 201);
    internships.push(await result.json());
  }
  const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await context.newPage();
  page.on('pageerror', error => errors.push(error.message));
  await loginPage(page, studentBase, prefix + 's');
  await page.getByRole('link', { name: 'Prakse', exact: true }).first().click();
  await page.getByRole('heading', { name: 'Prakse' }).waitFor();
  await page.getByLabel('Pretraga po nazivu').fill(prefix);
  await page.getByRole('button', { name: 'Pretraži', exact: true }).click();
  await page.getByText('Broj praksi: 12', { exact: true }).waitFor();
  await page.getByRole('button', { name: 'Sljedeća', exact: true }).click();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  assert.equal(new URL(page.url()).searchParams.get('page'), '1');
  await page.reload();
  await page.getByText('Stranica 2 od 2', { exact: true }).waitFor();
  await page.getByRole('button', { name: 'Prethodna', exact: true }).click();
  await page.getByLabel('Kompanija', { exact: true }).selectOption(String(companyRecord.id));
  const tech = await page.getByLabel('Tehnologija', { exact: true }).locator('option').evaluateAll(options => options.find(option => option.textContent.endsWith(' Java')).value);
  await page.getByLabel('Tehnologija', { exact: true }).selectOption(tech);
  await page.getByRole('button', { name: 'Pretraži', exact: true }).click();
  await page.getByText('Broj praksi: 6', { exact: true }).waitFor();
  await noOverflow(page);
  if (process.env.SCREENSHOT_DIR) {
    mkdirSync(process.env.SCREENSHOT_DIR, { recursive: true });
    await page.screenshot({ path: process.env.SCREENSHOT_DIR + '/student-catalog.png', fullPage: true });
  }
  await page.getByLabel('Pretraga po nazivu').fill('%_');
  await page.getByRole('button', { name: 'Pretraži', exact: true }).click();
  await page.getByText('Broj praksi: 1', { exact: true }).waitFor();
  await page.getByRole('link', { name: 'Detalji prakse ' + internships[0].title, exact: true }).click();
  await page.getByRole('heading', { name: internships[0].title, exact: true }).waitFor();
  await noOverflow(page);
  const staleApplication = await context.newPage();
  await staleApplication.goto(page.url());
  await staleApplication.getByRole('button', { name: 'Prijavi se na praksu', exact: true }).waitFor();
  await page.getByRole('button', { name: 'Prijavi se na praksu', exact: true }).click();
  await page.waitForURL(/\/applications\/\d+/);
  const applicationId = new URL(page.url()).pathname.split('/').at(-1);
  await page.getByText('Na čekanju', { exact: true }).waitFor();
  const [duplicate] = await Promise.all([
    staleApplication.waitForResponse(response => response.url().endsWith('/internships/' + internships[0].id + '/applications') && response.request().method() === 'POST'),
    staleApplication.getByRole('button', { name: 'Prijavi se na praksu', exact: true }).click()
  ]);
  assert.equal(duplicate.status(), 409);
  await staleApplication.getByRole('alert').waitFor();
  await noOverflow(staleApplication);
  await page.goto(studentBase + '/internships/' + internships[1].id);
  await page.getByRole('button', { name: 'Prijavi se na praksu', exact: true }).click();
  await page.waitForURL(/\/applications\/\d+/);
  assert.equal((await mutate(student, '/api/student/internships/' + internships[2].id + '/applications', 'POST', {})).status(), 201);
  const companyContext = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const companyPage = await companyContext.newPage();
  companyPage.on('pageerror', error => errors.push(error.message));
  await loginPage(companyPage, companyBase, prefix + 'c');
  const candidates = companyBase + '/candidates?internshipId=' + internships[0].id;
  await companyPage.goto(candidates);
  await companyPage.getByRole('link', { name: 'Pregled CV-a', exact: true }).click();
  await companyPage.getByRole('heading', { name: 'Browser Applicant', exact: true }).waitFor();
  await companyPage.goto(candidates);
  assert.equal((await companyContext.request.post(companyBase + '/candidates/decision', { form: { applicationId, internshipId: String(internships[0].id), status: 'ACCEPTED' } })).status(), 403);
  const staleDecision = await companyContext.newPage();
  await staleDecision.goto(candidates);
  await companyPage.getByRole('button', { name: 'Prihvati Browser Applicant', exact: true }).click();
  await companyPage.getByText('Prijava je prihvaćena.', { exact: true }).waitFor();
  assert.equal(await companyPage.getByRole('button', { name: 'Prihvati Browser Applicant', exact: true }).count(), 0);
  await staleDecision.getByRole('button', { name: 'Odbij Browser Applicant', exact: true }).click();
  await staleDecision.getByRole('alert').filter({ hasText: 'već odlučeno' }).waitFor();
  await staleDecision.getByText('Prihvaćena', { exact: true }).waitFor();
  await companyPage.goto(companyBase + '/candidates?internshipId=' + internships[1].id);
  await companyPage.getByRole('button', { name: 'Odbij Browser Applicant', exact: true }).click();
  await companyPage.getByText('Prijava je odbijena.', { exact: true }).waitFor();
  assert.equal(await companyPage.locator('input[type=search]').count(), 0);
  await noOverflow(companyPage);
  if (process.env.SCREENSHOT_DIR) await companyPage.screenshot({ path: process.env.SCREENSHOT_DIR + '/company-decisions.png', fullPage: true });
  assert.equal((await mutate(company, '/api/company/internships/' + internships[0].id, 'PUT', { ...internships[0], status: 'CLOSED' })).status(), 200);
  assert.equal((await mutate(faculty, '/api/faculty/companies/' + companyRecord.id + '/status', 'PATCH', { active: false })).status(), 200);
  await page.goto(studentBase + '/applications?q=' + prefix);
  await page.getByText('Broj prijava: 3', { exact: true }).waitFor();
  for (const status of ['Na čekanju', 'Prihvaćena', 'Odbijena']) await page.getByText(status, { exact: true }).waitFor();
  await noOverflow(page);
  if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: process.env.SCREENSHOT_DIR + '/student-history.png', fullPage: true });
  await page.getByLabel('Pretraga po nazivu').fill('%_');
  await page.getByRole('button', { name: 'Pretraži', exact: true }).click();
  await page.getByText('Broj prijava: 1', { exact: true }).waitFor();
  await page.getByRole('link', { name: 'Detalji prakse ' + internships[0].title, exact: true }).click();
  await page.getByRole('heading', { name: internships[0].title, exact: true }).waitFor();
  await page.getByText('Prihvaćena', { exact: true }).waitFor();
  await page.getByText('Praksa više nije dostupna. Prijava i odluka su sačuvane.', { exact: true }).waitFor();
  await page.reload();
  await page.getByText('Prihvaćena', { exact: true }).waitFor();
  await noOverflow(page);
  await page.getByRole('link', { name: 'Nazad na moje prijave', exact: true }).click();
  await page.getByText('Broj prijava: 1', { exact: true }).waitFor();
  assert.equal(new URL(page.url()).searchParams.get('q'), '%_');
  assert.deepEqual(errors, []);
  console.log('PASS: student title/company/technology search, pagination/reload, detail/apply and two-tab duplicates; company CV review, accept/reject, portal CSRF and stale decisions; all-status closed/inactive history and mobile rendering.');
} finally {
  await browser.close();
  await Promise.all([faculty.dispose(), company.dispose(), student.dispose()]);
  cleanup();
}
