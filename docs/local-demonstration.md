# Local demonstration and verification

## Clean setup

Use Java 21, Maven 3.9+, Node.js 24.15+ in major version 24, npm, Docker Engine and Docker Compose. Python 3 is needed for verification scripts. The initial build and image download require internet access. Check that ports 4200, 5432, 8080 and 8081 are free.

From the repository root:

```bash
mvn verify
cd student-web
npm ci
npm run build
cd ..
docker compose up -d --wait database
docker compose up -d portals
```

Start `./scripts/run-backend.sh` and `./scripts/run-student.sh` in separate terminals, both from the repository root. Wait for backend startup and Tomcat WAR deployment before opening the portals:

| Portal | Address | Account |
| --- | --- | --- |
| Student | http://localhost:4200 | `student.demo` |
| Faculty | http://localhost:8081/faculty/ | `faculty.demo` |
| Company | http://localhost:8081/company/ | `company.demo` |

The default `dev` profile creates the schema and synthetic data on the first startup and applies only pending migrations on later starts. Existing migrations are not edited or replayed. The database volume persists after `docker compose stop`; this preserves changes made during a demonstration. Empty-schema verification has its own temporary schema and does not reset the main demo database.

Run `python3 scripts/verify-foundation.py` once all applications are available on a freshly seeded development database. The check covers the live backend, Angular proxy, JSP, schema and exact demo record counts. If a database already contains additional records, use `python3 scripts/verify-fresh-database.py` to verify the seed in an isolated schema. Further integration and browser commands are listed by feature below.

`python3 scripts/verify-release.py` runs the API/database checks sequentially, including a temporary-schema startup and isolated recommendation fixtures. It requires the additional test-only PDF packages listed below. With Node, Playwright and Chromium installed, `--browser` also runs the six ordinary portal workflows. Set `PYTHONPATH`, `PLAYWRIGHT_MODULE_PATH` and optional `SCREENSHOT_DIR` as shown in the checks below; the runner passes the environment to its checks. Recommendation browser fixtures still use the separate fixture backend procedure because they temporarily replace port 8080. The release runner does not build packages or start the normal applications.

Do not enter any card or enable billing for AI. The application starts with AI disabled. To demonstrate live recommendations, follow [AI provider setup](#ai-provider-setup), configure a free API key only in ignored local configuration and restart the backend. Local protocol fixtures verify error handling separately and do not demonstrate real-model quality or quota.

## Demonstration sequence

Use separate browser profiles or private windows for the three roles so their sessions can be demonstrated independently. Interface text uses Serbian Latin in the Ijekavian dialect; source identifiers remain in English.

1. **Faculty administration:** Sign in as `faculty.demo`. Show paginated companies and students, the CSV example and company activation. Use a disposable company account to demonstrate activation/deactivation; the four seeded companies are active. Create temporary records for edits/imports instead of changing the baseline demonstration accounts.
2. **Company advertisements:** Sign in as `company.demo`. Open the internship list, view descriptions, technologies and dates, then create a separate draft advertisement. Show publish/close controls and the read-only faculty overview. Open `http://localhost:8080/rss/internships.xml`; only available advertisements appear.
3. **Student CV:** Sign in as `student.demo`. Open **Moj CV**, show structured sections, saved preview and search, then download the PDF. A JPEG/PNG photograph can be uploaded after saving text; an image is not required for startup.
4. **Student catalog and history:** Show title search, company/technology filters, pagination and an internship detail. **Moje prijave** retains pending, accepted and rejected records. Use a newly created advertisement to demonstrate applying without changing the three baseline examples.
5. **Company decision and private CV:** Open that advertisement's **Prijavljeni studenti**, inspect the current CV and PDF, then accept or reject the new pending application. Reload the student's history to show the decision. The decision is final.
6. **Practice tracking.** Open the accepted **Praksa za Java programera** under student **Moje prakse**. Show weekly activities and both evaluations. Company and faculty open **Prakse → Pregled dnevnika** to show their independent feedback and grade forms. New diary entries use a Monday whose week overlaps the displayed internship dates.
7. **Recommendations:** Follow the [key-free recommendation demo](../README.md#try-the-recommendation-demo) or use a configured provider. Open **Preporuke** after saving a CV. Show ranked cards, explanations, match estimates, title search, pagination and detail links. Current results are cached; CV/catalog changes require generation again. Provider quota failures offer an explicit retry and leave ordinary catalog use available.
8. **Account/session behavior:** Show logout and guest redirects. Demonstrate password changes with a disposable company account: the change ends its existing sessions and requires signing in with the new password.

Creating or changing advertisements affects the AI catalog fingerprint. Demonstrate recommendations after finishing advertisement edits to avoid unnecessary free-tier calls. Searches and pagination reuse current results. AI scores are estimates rather than guaranteed assessments.

## Verification and practical limits

Build checks, repository/service/HTTP tests, live PostgreSQL integration and Chromium viewport checks cover different boundaries. A mocked repository or local model fixture is not evidence of actual database persistence or a real external model; the plan distinguishes these results. Browser checks at 390-by-844 emulate a narrow screen and do not replace a physical-device check.

The current environment uses local HTTP. Physical mobile-device and HTTPS deployment testing remain pending. HTTPS deployment requires secure-cookie configuration, hosting and a TLS certificate. Sessions are held in backend memory and expire on restart. Generation coordination targets one backend process. Gemini/Ollama transports have fixture coverage, while actual Groq inference was separately verified on 2026-11-24.

Demo advertisement dates are relative to the first database initialization; they do not move forward on every startup. An old persistent demo database may therefore have expired advertisements. Update dates through the company portal when preparing a later presentation; history and diaries remain retained.

Stop backend and Angular with Ctrl+C and run `docker compose stop`. After rebuilding a WAR, use `docker compose restart portals` so Tomcat deploys the new version.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Backend cannot connect to PostgreSQL | Run `docker compose ps`; wait for the database health check; check port 5432 and local properties. |
| JSP portal cannot reach backend | Start the backend on its default interface; Compose uses `host.docker.internal:8080`. A backend bound only to `127.0.0.1` is inaccessible from Tomcat's container. |
| JSP path returns 404 after initial startup | Wait for Tomcat to deploy the WAR; confirm both files exist under their modules' `target/` directories; inspect `docker compose logs portals`. |
| Docker installed through Snap cannot find Compose files in `/tmp` | Keep the checkout under your home directory; Snap confinement may hide temporary directories. |
| Angular API requests fail | Start the backend and use `run-student.sh`, which configures the development API proxy. |
| Login is lost after restart | Sign in again; backend sessions are in memory. |
| Recommendations are unconfigured or rate-limited | Check the selected provider and local key, restart the backend after configuration edits, and respect the displayed retry interval. Do not activate billing. |
| A submitted form reports a conflict | Reload the current record, review the other change and resubmit intentionally; stale edits do not overwrite saved data. |

Inspect startup logs locally when needed. Do not include local configuration or provider credentials in diagnostic reports.

## Authentication checks

With all applications running, run `python3 scripts/verify-authentication.py`. This tests authentication, role boundaries, CSRF and session revocation against the development database. It briefly deactivates `company.demo` and restores it in a finally block; run it against local demonstration data only.

Optional browser checks require Playwright and Chromium. For an installation outside the repository:

```bash
npm install --prefix /tmp/internhub-browser playwright
/tmp/internhub-browser/node_modules/.bin/playwright install chromium
PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-authentication-browser.mjs
```

The browser check exercises login, invalid credentials, reload, logout, guest redirects and a mobile viewport in all three portals. Authentication never stores passwords or bearer tokens in browser storage. Restarting the backend expires its in-memory sessions; users sign in again.

## Faculty management

Sign in at `http://localhost:8081/faculty/` with `faculty.demo` / `InternHub123!`. The faculty workspace provides company account creation, activation/deactivation, student records and CSV import. Lists are paginated without search controls.

Company creation also creates the company login account. Deactivating its account prevents sign-in and revokes existing backend sessions on their next request. Student creation creates the student account and record together. Student edits change profile fields; the username stays unchanged. Deletion is refused when an internship application or recommendation history references the student. This preserves history; removing an unreferenced student also removes its CV data and login account.

CSV imports use UTF-8, comma separation and exactly this header:

```csv
username,password,indexNumber,firstName,lastName,email
```

A ready-to-import fictional example is available in [students-import.csv](examples/students-import.csv). These three accounts are not preloaded. [students.csv](examples/students.csv) lists eleven already seeded demonstration students and is a reference, so reimporting it into the populated scenario reports duplicates. Passwords in that file are demonstration credentials only. CSV quoting supports embedded commas, and a UTF-8 byte-order mark is accepted. The default limits are 1 MiB and 100 student records per upload. The header is row 1; validation errors identify the affected record. Any invalid row or duplicate rejects the entire file, with no partial import. Existing students are not overwritten.

New accounts require a username of up to 100 letters, digits, dots, underscores or hyphens and a password of at least eight characters, bounded to 72 UTF-8 bytes for BCrypt. Profile field limits follow the database schema. Authoritative validation and transactions run in the backend.

With the backend running against local demonstration data, run `python3 scripts/verify-faculty-management.py` for faculty management integration checks. The script creates uniquely named temporary records and removes them in a finally block. The existing authentication and foundation checks remain available.

For browser verification of faculty management, run `PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-faculty-browser.mjs` after the optional Playwright setup above. Run the management API and browser checks sequentially against local demonstration data. Both clean up their uniquely named test accounts.

## Internships and RSS

Sign in at `http://localhost:8081/company/` with `company.demo` / `InternHub123!`, then open **Oglasi za praksu**. Create a draft, provide its title, description, dates and comma-separated technologies, and select Objavljeno when it should become available. Requirements are optional. Each company manages only its own advertisements.

The faculty portal adds **Prakse**, a read-only list and details of all advertisements, including drafts, closed and archived records. Both JSP portals use pagination without search controls. On narrow screens, tables scroll horizontally to expose every column and action.

Saving an edit submits the revision loaded with the form. A conflict means another edit has already been saved; reload the record before trying again. An advertisement with application or recommendation history must be closed or archived to preserve those references. Unreferenced advertisements can be deleted after confirmation.

Open `http://localhost:8080/rss/internships.xml` for the RSS feed. It includes published, unexpired internships from active companies; its item links open the public detail API. Drafts, closed/archived advertisements, ended practices and inactive companies are excluded. RSS settings, public URLs, limits and the business time zone are configured in backend properties.

With the local development backend running, `python3 scripts/verify-internships.py` checks company ownership, lifecycle, faculty visibility and RSS. It creates temporary companies/advertisements and removes them after the check. Run live data-mutating verification scripts sequentially against demonstration data.

For the matching browser workflow check, use `PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-internships-browser.mjs` after the optional Playwright setup above. Run it from the repository root against local demonstration data; it provisions a temporary company and removes its records afterwards.

## CV, photograph and PDF

Open the student portal and choose **Moj CV**. Personal/contact fields in the CV can differ from the faculty registry record. Add education or training, work or internship experience, skills and interests, then save. The **Pregled** page shows the saved document and allows searching its displayed sections; **Preuzmi PDF** always exports the entire saved CV.

Save text changes before uploading or removing a photograph. Accepted images are JPEG/PNG up to 2 MiB and 2048 pixels per side, with at most 4,194,304 pixels. The backend validates image content and re-encodes it before storing it. Saving an older version produces a conflict; reload the current version before editing again.

In the company portal, open one of your internships, choose **Prijavljeni studenti**, then **Pregled CV-a**. Only existing applicants to that company's internships are accessible. The seeded applications provide examples of every decision status. The viewer provides an authorized photo and PDF download. No CV is exposed through the public internship API or RSS.

PDFs are generated locally without an external service. Font files and their distribution license are bundled in `backend/src/main/resources/fonts`. Default limits allow 20 education records, 20 experience records, 50 skills and 20 interests; backend properties define supported limits.

CV API/PDF verification requires test-only Python packages, separate from application runtime:

```bash
python3 -m pip install --target /tmp/internhub-pdf-tools pypdf pypdfium2 Pillow
PYTHONPATH=/tmp/internhub-pdf-tools python3 scripts/verify-cv.py
```

Run against the local development database. The script creates temporary accounts and application fixtures, checks private access and image/PDF content, and removes its test records afterwards. Migration V3 is applied automatically during backend startup; the existing faculty/student data is preserved.

For browser CV checks, run `PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-cv-browser.mjs` using the optional Playwright setup above. `python3 scripts/verify-fresh-database.py` verifies initial migrations in a temporary schema and launches a short-lived second backend; it leaves the main development schema unchanged. Run data-mutating checks sequentially.

## Internship applications

In the student portal, choose **Prakse** to search titles and filter by company and technology. The paginated table links to a separate details page. Choose **Prijavi se na praksu** to submit one pending application. A saved CV is encouraged but is not required. An existing application is shown instead of another apply button.

**Moje prijave** includes pending, accepted and rejected applications. Search by title and open an application to see its dates, current advertisement details and decision. History remains accessible if the company is deactivated or the advertisement is closed, archived or no longer within its available dates. History shows current advertisement/CV content rather than immutable submission snapshots.

In the company portal, open **Oglasi za praksu → Pregled → Prijavljeni studenti**. Review the CV, then choose **Prihvati** or **Odbij** for a pending application. Decisions are final; an older open tab displays a conflict if someone has already decided. Only applications to the signed-in company's internships can be changed. Application and decision timestamps are retained. Company/faculty screens have no search controls.

Migration V4 adds an index for ordered student application history without changing existing applications. Search/page limits are configurable in backend properties. The catalog uses the same availability rules as RSS: published advertisement, active company and an end date on or after today's business date.

With all applications running, verify the live API/database flow and the browser flow sequentially:

```bash
python3 scripts/verify-applications.py
PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-applications-browser.mjs
```

Both checks create temporary accounts and advertisements and remove them afterwards. The API check includes competing submissions/decisions using independent sessions. The browser check covers actual student filters, application forms, company decisions, stale tabs, closed/inactive history and a 390-by-844 viewport. Optional `SCREENSHOT_DIR=/tmp/internhub-applications-screenshots` saves browser screenshots outside the repository.

## Practice diaries, evaluations and company password

Students open **Moje prakse** or **Otvori dnevnik rada** on an accepted application. Search practices by title, open a diary, and choose the Monday of a week that overlaps the practice period. Save activities, edit an existing week, or confirm its deletion. Search activities and page through entries. If another tab has changed an entry, the draft remains visible until **Učitaj posljednji unos** is selected. Copy any unsaved text before reloading.

Company and faculty portals provide **Prakse → Pregled dnevnika**. Both can read the diary and the two independent evaluations. The company records feedback with an optional grade. Faculty records a grade with optional feedback. The default grade range is 1–10 and can be changed in backend properties. Students see both results and can use **Osvježi komentare** without changing their diary draft. These pages remain available after an advertisement closes. Student and faculty history also remain available after company deactivation.

Companies open **Promjena lozinke**, enter the current password and confirm a different new password. The successful change signs out the current portal and revokes other old sessions on their next request. Sign in using the new password. Passwords are not returned in forms or responses, and the existing BCrypt length limit of 72 UTF-8 bytes applies.

The seeded accepted **Praksa za Java programera** provides a diary to try. Development-only migration V7 adds two clearly labeled synthetic entries and company/faculty evaluations, preserving existing entries and evaluations. New accepted applications appear automatically. Migration V5 provides record revisions and preserves existing accounts and practice data. No external service is used by these features.

With all applications running, run these checks sequentially against local demonstration data:

```bash
python3 scripts/verify-tracking.py
PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-tracking-browser.mjs
```

The checks create and remove temporary accounts, applications, diaries and evaluations. Password changes affect only temporary test companies. Optional `SCREENSHOT_DIR=/tmp/internhub-tracking-screenshots` saves mobile screenshots outside the repository.

## AI provider setup

Create `config/backend.local.properties` (already ignored by Git), or copy the existing example. Select one provider and add its key locally:

```properties
internhub.ai.enabled=true
internhub.ai.provider=groq
internhub.ai.api-key=YOUR_LOCAL_API_KEY
```

Groq keys are created in [Groq Console](https://console.groq.com/keys). Stay on its Free tier; the Developer tier is a paid upgrade. Read the current [rate limits](https://console.groq.com/docs/rate-limits) and [billing FAQ](https://console.groq.com/docs/billing-faqs). The default endpoint is `https://api.groq.com/openai/v1`, with `openai/gpt-oss-20b` as the default model.

For Gemini, change `internhub.ai.provider=gemini` and use a key from [Google AI Studio](https://aistudio.google.com/apikey). Confirm the project's Free tier without linking billing or buying credits. Its API key/project is separate from using the Gemini consumer app; see [API keys](https://ai.google.dev/gemini-api/docs/api-key), [billing](https://ai.google.dev/gemini-api/docs/billing) and [pricing](https://ai.google.dev/gemini-api/docs/pricing). The default endpoint is `https://generativelanguage.googleapis.com/v1beta/openai`, with `gemini-3.5-flash-lite` as the default model. These provider defaults were selected from official documentation on 2026-11-23; actual model access and quota must be checked with the account being used.

An optional local alternative uses `internhub.ai.provider=ollama`, `internhub.ai.base-url=http://localhost:11434` and `internhub.ai.model=qwen3:1.7b`; it does not require a key. Install/run Ollama and download the chosen local model yourself before selecting it. Models and runtime files remain outside this repository. See [Ollama local API](https://docs.ollama.com/api/chat). Ollama transport is covered by local protocol tests; live checks for each provider are listed in the plan.

Leave URL/model settings blank to use the selected provider's defaults, or override them in the local file. `INTERNHUB_AI_API_KEY` is also supported as an environment variable. Never put an actual key in source, a commit, the browser or a chat message. Restart the backend after changing configuration. The application does not enable billing or switch providers automatically.

## Recommendation fixture verification

These checks use an explicit local HTTP model fixture and temporary accounts; they do not call Groq/Gemini or prove a real model's quality/quota. With PostgreSQL running and the backend built:

```bash
python3 scripts/verify-recommendations.py
```

The API check starts its own short-lived backend on a free port. It checks full-catalog coverage, minimized profile fields, cache/ranking/pagination, source changes, concurrent generation and invalid/quota/timeout responses, then removes its records.

For browser checks, stop the normal backend and start this fixture backend on port 8080:

```bash
python3 scripts/recommendation_test_support.py --backend-port 8080
```

Keep Angular running in another terminal, then run:

```bash
PLAYWRIGHT_MODULE_PATH=/tmp/internhub-browser/node_modules/playwright/index.mjs node scripts/verify-recommendations-browser.mjs
```

The browser check verifies that port 8080 is owned by this fixture configuration before proceeding. It tests automatic generation, cards, cache reuse, search/pagination/back navigation, quota countdowns and safe failures at 390-by-844. Stop the fixture with Ctrl+C; run the normal backend afterwards to use local provider settings. `SCREENSHOT_DIR` optionally saves screenshots outside the repository. Real-provider validation is performed separately with the selected Free-tier account.
