/** Live faculty workflows with temporary development data; requires Playwright Chromium. */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const prefix = 'ui_' + randomUUID().replaceAll('-', '').slice(0, 12);
const password = 'FacultyTest123!';
const base = 'http://localhost:8081/faculty';
const browser = await chromium.launch({ headless: true, channel: 'chromium' });
async function fill(page, fields) {
  for (const [key, value] of Object.entries(fields)) await page.locator(`[name="${key}"]`).fill(value);
}
async function login(page, origin, username) {
  await page.goto(origin + '/login');
  await fill(page, {username, password: username === 'faculty.demo' ? 'InternHub123!' : password});
  await page.getByRole('button', {name: 'Prijava'}).click();
  await page.waitForURL(url => url.pathname.endsWith('/home'));
}
async function rowByUsername(page, username) {
  for (let count = 0; count < 100; count++) {
    const row = page.locator('tbody tr').filter({hasText: username});
    if (await row.count()) return row;
    const next = page.getByRole('link', {name: 'Sljedeća', exact: true});
    assert(await next.count(), 'Account not found across list pages: ' + username);
    await next.click();
  }
  throw new Error('Account pagination did not finish');
}
function cleanup() {
  const condition = `LEFT(username,${prefix.length})='${prefix}'`;
  const sql = `BEGIN; DELETE FROM cv_profiles WHERE student_id IN (SELECT id FROM students WHERE account_id IN (SELECT id FROM user_accounts WHERE ${condition})); DELETE FROM students WHERE account_id IN (SELECT id FROM user_accounts WHERE ${condition}); DELETE FROM companies WHERE account_id IN (SELECT id FROM user_accounts WHERE ${condition}); DELETE FROM user_accounts WHERE ${condition}; COMMIT;`;
  execFileSync('docker', ['compose','exec','-T','database','psql','-U','internhub','-d','internhub','-v','ON_ERROR_STOP=1'], {input:sql,stdio:['pipe','ignore','pipe']});
}
try {
  const context = await browser.newContext({viewport:{width:390,height:844}});
  const page = await context.newPage();
  const errors=[]; page.on('pageerror', error => errors.push(error.message));
  await login(page, base, 'faculty.demo');
  await page.goto(base+'/companies/new');
  await fill(page,{username:prefix+'_company', password, name:'UI Test Company', email:prefix+'@example.test'});
  await page.getByRole('button',{name:'Sačuvaj',exact:true}).click();
  await page.waitForURL(url=>url.pathname.endsWith('/companies'));
  let company=page.locator('tr').filter({hasText:prefix+'_company'});
  await company.waitFor();
  const companyContext=await browser.newContext();
  const companyPage=await companyContext.newPage();
  await login(companyPage,'http://localhost:8081/company',prefix+'_company');
  await company.getByRole('button',{name:'Deaktiviraj',exact:true}).click();
  await page.getByRole('status').waitFor();
  await companyPage.reload(); await companyPage.waitForURL(/\/login/);
  await page.locator('tr').filter({hasText:prefix+'_company'}).getByRole('button',{name:'Aktiviraj',exact:true}).click();
  await page.getByRole('status').waitFor();
  await companyContext.close();
  await page.goto(base+'/students/new');
  await fill(page,{username:prefix+'_student',password,indexNumber:prefix+'_index',firstName:'Browser',lastName:'Student',email:prefix+'_student@example.test'});
  await page.getByRole('button',{name:'Sačuvaj',exact:true}).click();
  await page.waitForURL(url=>url.pathname.endsWith('/students'));
  let student=await rowByUsername(page,prefix+'_student');
  await student.getByRole('link',{name:'Izmijeni',exact:true}).click();
  await page.locator('[name="firstName"]').fill('Updated');
  await page.getByRole('button',{name:'Sačuvaj',exact:true}).click();
  student=await rowByUsername(page,prefix+'_student');
  await student.getByText('Updated Student',{exact:true}).waitFor();
  await student.locator('[name="confirm"]').check();
  await student.getByRole('button',{name:'Obriši',exact:true}).click();
  await student.waitFor({state:'detached'});
  const seed=await rowByUsername(page,'student.demo');
  await seed.locator('[name="confirm"]').check();
  await seed.getByRole('button',{name:'Obriši',exact:true}).click();
  await page.getByRole('alert').first().waitFor();
  assert((await page.locator('body').innerText()).includes('sačuvane prijave ili preporuke'));
  const header='username,password,indexNumber,firstName,lastName,email\n';
  await page.goto(base+'/students/import');
  await page.getByRole('button',{name:'Uvoz studenata',exact:true}).click();
  await page.getByRole('alert').filter({hasText:'Izaberite CSV datoteku.'}).waitFor();
  assert.equal(await page.locator('#file-button').evaluate(button => document.activeElement === button),true);
  assert(!(await page.locator('body').innerText()).includes('Choose File'));
  await page.locator('[name="file"]').setInputFiles({name:'invalid.csv',mimeType:'text/csv',buffer:Buffer.from(header+`${prefix}_bad1,${password},${prefix}_bad1,Valid,Student,${prefix}_bad1@example.test\n${prefix}_bad2,${password},${prefix}_bad2,Invalid,Student,invalid-email\n`)});
  await page.getByRole('button',{name:'Uvoz studenata',exact:true}).click();
  await page.getByText(/Red 3:/).waitFor();
  const csv='\uFEFF'+header+`${prefix}_csv1,${password},${prefix}_csv1,"Anne, Marie",Student,${prefix}_csv1@example.test\n${prefix}_csv2,${password},${prefix}_csv2,Second,Student,${prefix}_csv2@example.test\n`;
  await page.locator('[name="file"]').setInputFiles({name:'valid.csv',mimeType:'text/csv',buffer:Buffer.from(csv)});
  await page.getByRole('button',{name:'Uvoz studenata',exact:true}).click();
  await page.waitForURL(url=>url.pathname.endsWith('/students'));
  await page.getByRole('status').filter({hasText:'Uvezeno studenata: 2.'}).waitFor();
  assert.equal(await page.locator('tr').filter({hasText:prefix+'_bad1'}).count(),0);
  await (await rowByUsername(page,prefix+'_csv1')).waitFor();
  assert.equal(await page.locator('input[type="search"]').count(),0);
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Mobile viewport overflow');
  if(process.env.SCREENSHOT_DIR) await page.screenshot({path:process.env.SCREENSHOT_DIR+'/faculty-students.png',fullPage:true});
  assert.deepEqual(errors,[]);
  console.log('PASS: faculty browser company creation/status/revocation, student CRUD/history protection, CSV row errors/atomic import, and mobile layout.');
} finally {
  await browser.close();
  cleanup();
}
