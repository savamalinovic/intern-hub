/** Requires Playwright and its Chromium browser; see README for the optional setup. */
import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const browser = await chromium.launch({ headless: true, channel: 'chromium' });
try {
  for (const [origin, user, route] of [
    ['http://localhost:4200', 'student.demo', '/dashboard'],
    ['http://localhost:8081/faculty', 'faculty.demo', '/home'],
    ['http://localhost:8081/company', 'company.demo', '/home']
  ]) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const page = await context.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.goto(origin + route);
    await page.waitForURL(/\/login/);
    assert.equal(await page.locator('html').getAttribute('lang'), 'sr-Latn');
    assert.equal(await page.locator('.brand, .brand-mark').count(), 0, 'Application logo remains on the login page');
    assert(!(await page.locator('body').innerText()).includes('InternHub'), 'Visible application wordmark remains');
    assert(!/welcome|your next chapter|starts here/i.test(await page.locator('body').innerText()));
    assert(await page.getByRole('heading', { name: 'Prijava', exact: true }).evaluate(e => parseFloat(getComputedStyle(e).fontSize) <= 26));
    if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.SCREENSHOT_DIR}/${user}-login.png`, fullPage: true });
    if (origin.includes(':8081')) {
      const validation = await page.locator('#username').evaluate(input => { input.reportValidity(); return input.validationMessage; });
      assert.equal(validation, 'Popunite ovo polje.');
    }
    await page.locator('#username').fill(user);
    await page.locator('#password').fill('incorrect');
    await page.getByRole('button', { name: 'Prijava' }).click();
    await page.getByRole('alert').waitFor();
    assert(page.url().includes('/login'));
    await page.locator('#password').fill('InternHub123!');
    await page.getByRole('button', { name: 'Prijava' }).click();
    await page.waitForURL(url => url.pathname.endsWith(route));
    await page.getByRole('heading', { name: 'Početna', exact: true }).waitFor();
    await page.getByText(origin.includes(':8081') ? 'Korisnik: ' + user : user, { exact: true }).first().waitFor();
    assert(!/[ÃÂÄÅ�]/.test(await page.locator('body').innerText()), 'Broken UTF-8 interface text');
    await page.reload();
    await page.getByRole('heading', { name: 'Početna', exact: true }).waitFor();
    await page.getByText(origin.includes(':8081') ? 'Korisnik: ' + user : user, { exact: true }).first().waitFor();
    if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.SCREENSHOT_DIR}/${user}.png`, fullPage: true });
    const cookies = await context.cookies();
    assert(cookies.some(cookie => cookie.httpOnly && cookie.sameSite === 'Lax'));
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Mobile page overflows');
    await page.getByRole('button', { name: 'Odjava' }).click();
    await page.waitForURL(/\/login/);
    await page.goto(origin + route);
    await page.waitForURL(/\/login/);
    assert(!/[ÃÂÄÅ�]/.test(await page.locator('body').innerText()), 'Broken UTF-8 interface text');
    assert.deepEqual(errors, [], 'Browser runtime errors');
    await context.close();
  }
  console.log('PASS: all three portals redirect guests, reject bad credentials, sign in, survive reload, sign out and fit a mobile viewport.');
} finally {
  await browser.close();
}
