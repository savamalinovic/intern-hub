/** Live internship workflows using temporary local development data. */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
const { chromium, request } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const prefix='uib_'+randomUUID().replaceAll('-','').slice(0,12);
const password='InternshipTest123!';
const companyBase='http://localhost:8081/company';
const facultyBase='http://localhost:8081/faculty';
const backend='http://localhost:8080';
const api=await request.newContext({baseURL:backend});
const browser=await chromium.launch({headless:true,channel:'chromium'});
async function mutate(path,method,data){
 const csrf=await (await api.get('/api/auth/csrf')).json();
 return api.fetch(path,{method,data,headers:{[csrf.headerName]:csrf.token}});
}
async function signIn(page,base,username,password){
 await page.goto(base+'/login');
 await page.locator('#username').fill(username);await page.locator('#password').fill(password);
 await page.getByRole('button',{name:'Prijava',exact:true}).click();await page.waitForURL(/\/home$/);
}
function cleanup(){
 const condition=`LEFT(username,${prefix.length})='${prefix}'`;
 execFileSync('docker',['compose','exec','-T','database','psql','-U','internhub','-d','internhub','-v','ON_ERROR_STOP=1'],{input:`BEGIN; DELETE FROM internships WHERE company_id IN (SELECT id FROM companies WHERE account_id IN (SELECT id FROM user_accounts WHERE ${condition})); DELETE FROM companies WHERE account_id IN (SELECT id FROM user_accounts WHERE ${condition}); DELETE FROM user_accounts WHERE ${condition}; DELETE FROM technologies WHERE LEFT(name,${prefix.length})='${prefix}' AND NOT EXISTS(SELECT 1 FROM internship_technologies WHERE technology_id=technologies.id); COMMIT;`,stdio:['pipe','ignore','pipe']});
}
try{
 assert.equal((await mutate('/api/auth/login','POST',{username:'faculty.demo',password:'InternHub123!',role:'FACULTY'})).status(),200);
 assert.equal((await mutate('/api/faculty/companies','POST',{username:prefix,password,name:'Browser Internship Company',email:prefix+'@example.test',active:true})).status(),201);
 const companyContext=await browser.newContext({viewport:{width:390,height:844}});
 const page=await companyContext.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await signIn(page,companyBase,prefix,password);
 await page.getByRole('link',{name:'Oglasi za praksu',exact:true}).first().click();
 await page.getByRole('link',{name:'Dodaj praksu',exact:true}).click();
 const title=prefix+' & <Practice>';
 await page.locator('[name="title"]').fill(title);
 await page.locator('[name="description"]').fill('Learn Java & Angular. <script>window.untrustedExecuted=true</script>');
 await page.locator('[name="requirements"]').fill('Basic SQL & curiosity');
 await page.locator('[name="startDate"]').fill('2090-05-01');
 await page.locator('[name="endDate"]').fill('2090-06-30');
 await page.locator('[name="technologies"]').fill(prefix+' Java, '+prefix+' Angular');
 assert.equal(await page.locator('[name="status"]').inputValue(),'DRAFT');
 await page.getByRole('button',{name:'Sačuvaj praksu',exact:true}).click();await page.waitForURL(/\/internships$/);
 await page.locator('tr').filter({hasText:title}).getByRole('link',{name:'Pregled',exact:true}).click();
 await page.getByRole('heading',{name:title,exact:true}).waitFor();
 assert.equal(await page.evaluate(()=>window.untrustedExecuted),undefined);
 const id=new URL(page.url()).searchParams.get('id');assert(id);
 assert.equal((await api.get('/api/public/internships/'+id)).status(),404);
 const facultyContext=await browser.newContext({viewport:{width:390,height:844}});const faculty=await facultyContext.newPage();
 await signIn(faculty,facultyBase,'faculty.demo','InternHub123!');
 await faculty.getByRole('link',{name:'Oglasi za praksu',exact:true}).first().click();
 await faculty.locator('tr').filter({hasText:title}).getByRole('link',{name:'Pregled',exact:true}).click();
 await faculty.getByRole('heading',{name:title,exact:true}).waitFor();
 assert.equal(await faculty.getByRole('link',{name:'Izmijeni praksu',exact:true}).count(),0);
 await page.getByRole('link',{name:'Izmijeni praksu',exact:true}).click();
 const second=await companyContext.newPage();await second.goto(companyBase+'/internships/edit?id='+id);
 await second.locator('[name="description"]').fill('Updated public practice & <details>');
 await second.locator('[name="status"]').selectOption('PUBLISHED');
 await second.getByRole('button',{name:'Sačuvaj praksu',exact:true}).click();await second.waitForURL(/\/internships$/);
 const [stale]=await Promise.all([page.waitForResponse(r=>r.url().includes('/internships/edit')&&r.request().method()==='POST'),page.getByRole('button',{name:'Sačuvaj praksu',exact:true}).click()]);
 assert.equal(stale.status(),409);await page.getByRole('alert').waitFor();
 await page.getByRole('link',{name:'Učitaj posljednju verziju',exact:true}).click();
 assert.equal(await page.locator('[name="description"]').inputValue(),'Updated public practice & <details>');
 assert.equal((await api.get('/api/public/internships/'+id)).status(),200);
 const rss=await (await api.get('/rss/internships.xml')).text();assert(rss.includes(prefix));
 await page.locator('[name="status"]').selectOption('CLOSED');
 await page.getByRole('button',{name:'Sačuvaj praksu',exact:true}).click();await page.waitForURL(/\/internships$/);
 assert.equal((await api.get('/api/public/internships/'+id)).status(),404);
 await page.locator('tr').filter({hasText:title}).getByRole('link',{name:'Pregled',exact:true}).click();
 assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Company mobile page overflow');
 if(process.env.SCREENSHOT_DIR)await page.screenshot({path:process.env.SCREENSHOT_DIR+'/company-internship.png',fullPage:true});
 await page.locator('[name="confirm"]').check();await page.getByRole('button',{name:'Obriši praksu',exact:true}).click();await page.waitForURL(/\/internships$/);
 assert.equal(await page.locator('tr').filter({hasText:title}).count(),0);
 await faculty.goto(facultyBase+'/internships');
 assert(await faculty.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Faculty mobile page overflow');
 assert.equal(await faculty.locator('input[type="search"]').count(),0);
 if(process.env.SCREENSHOT_DIR)await faculty.screenshot({path:process.env.SCREENSHOT_DIR+'/faculty-internships.png',fullPage:true});
 assert.deepEqual(errors,[]);
 console.log('PASS: company draft/create/detail/publish/edit, stale-form conflict, close/delete, faculty read-only draft visibility, public/RSS eligibility, escaped text and mobile layouts.');
}finally{
 await browser.close();await api.dispose();cleanup();
}
