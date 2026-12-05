# Milestone plan

Milestones 1 through 8 were reviewed and merged. Milestone 9 is implemented and verified, awaiting review. The user approved a follow-up interface simplification and Serbian localization on 2026-11-27.

| # | Milestone | Status | Scope and review evidence |
|---|---|---|---|
| 1 | Foundation | COMPLETE | Establish the four application foundations, local PostgreSQL and Tomcat setup, initial data model, configuration and documentation. Verify builds and integration. |
| 2 | Authentication | COMPLETE | Role-based login, account status and backend authorization for the three portals. |
| 3 | Faculty management | COMPLETE | Company and student CRUD, company account activation, and student CSV import. |
| 4 | Internships and RSS | COMPLETE | Company internship CRUD, faculty overview and backend RSS feed. |
| 5 | CV and PDF | COMPLETE | Student Europass CV and photo, company CV viewing and PDF download. |
| 6 | Applications | COMPLETE | Student search, filters, application and complete history; company applicant decisions. |
| 7 | Practice tracking | COMPLETE | Weekly diaries, company feedback, faculty grades and company password changes. |
| 8 | Recommendations | COMPLETE | Configurable free AI integration, scoring, ranking and student recommendation cards. |
| 9 | Final validation and submission | AWAITING_REVIEW | End-to-end validation, test data, data model and submission readiness. |
| 10 | Plain Serbian interface | AWAITING_REVIEW | Remove welcome/promotional decoration; localize all portal text, validation, PDF/RSS, AI explanations and demo content to Serbian Latin Ijekavian. |
| 11 | Expanded demo scenario | AWAITING_REVIEW | Remove remaining wordmarks; four companies with six internships each, twelve student CVs/photos, CSV fixtures and zero to three applications per internship. |
| 12 | Interface readability refinement | AWAITING_REVIEW | Moderate blue-gray styling, clearer forms/tables/navigation and responsive review across all three portals. |
| 13 | Recommendation demo and documentation | AWAITING_REVIEW | Readable project overview, key-free recommendation demo and small live ranking evaluation. |

## Implementation decisions

Application workflow uses the existing unique student/internship constraint and PENDING/ACCEPTED/REJECTED statuses, with final company decisions. Diaries use accepted applications and Monday-starting weeks that overlap the practice dates; the default configurable grade scale is 1–10. These workflow choices are documented in requirements and architecture. Groq access and usable quota were verified with the locally supplied key on 2026-11-24. Model availability and account limits remain configurable; a Gemini consumer subscription does not establish API quota.

## Open issue

Milestone 9 is ready for review. Physical-device and HTTPS deployment checks remain documented manual checks; no such deployment was performed. Source submission and local demonstration are verified.

## Dependencies and completion criteria

| Milestone | Dependencies | Completion evidence and visible result |
| --- | --- | --- |
| 1 | Approved plan | All builds pass, migrations and live connectivity work; initial pages open in all portals. |
| 2 | 1 | Three roles can sign in and out; invalid credentials, wrong roles and inactive companies are rejected. |
| 3 | 2 | Faculty can manage company accounts and students and import a CSV with actionable validation errors. |
| 4 | 3 | A company can manage its own advertisements; faculty can view all advertisements; RSS exposes their public information. |
| 5 | 2, 3 | CV sections and photo survive reload; Europass-style PDF includes expected content and supported characters. |
| 6 | 4, 5 | A student searches and applies; company reviews CV and decides; student retains every application status. |
| 7 | 6 | Weekly diary, company feedback and faculty evaluation are visible only to authorized participants; companies can change their own passwords. |
| 8 | 4, 5 | A real free API returns validated scores, up to five cards display, and quota or provider failures are handled. |
| 9 | All prior milestones | Clean-environment startup, role scenarios, responsive layouts, source, model and test data are ready for submission. |

## Foundation verification — 2026-11-18

- `mvn verify`: all Java modules built; two backend tests passed.
- `npm run build` in `student-web`: Angular production build passed on Node 24.22.3.
- Fresh local PostgreSQL initialization applied schema and development-data migrations successfully.
- `python3 scripts/verify-foundation.py`: passed backend HTTP, Angular API proxy, both rendered JSP pages and their styles, four demo accounts, all three application statuses, six rejected invalid-data transactions, and absence of custom database routines/triggers.
- No browser rendering or mobile-device visual review was performed; responsive CSS is present, and visual review remains open.
- No live model API was called; integration is intentionally deferred to milestone 8.


## Authentication verification — 2026-11-18

- Full Maven verification passed: nine tests, including real HTTP requests against an embedded server, cookie/session rotation, role boundaries, CSRF, failed re-login, account revocation, idle expiry and password-safe logging. Repository responses are mocked in this test suite; live PostgreSQL is checked separately.
- Live PostgreSQL checks passed for all three roles, generic credential rejection, wrong-portal credentials, inactive companies, session revocation, logout and CSRF. JSP checks passed for form-token rejection, browser-session isolation and protected-page redirects.
- Chromium checks passed at a 390-by-844 viewport in all three portals: guest redirect, invalid credentials, successful login, reload persistence, HttpOnly/SameSite cookies, logout and no horizontal overflow or browser runtime errors. Student and faculty dashboard screenshots were also inspected.
- Angular production build and both JSP WAR packages passed. The foundation integration check remains passing with anonymous JSP routes now redirecting to login.
- Real mobile-device testing and HTTPS deployment were not performed; local development uses HTTP. Persistent sessions across backend restarts are outside this milestone.


## Faculty management verification — 2026-11-18

- Backend package passed all 20 tests: nine authentication/status tests and 11 CSV/service tests. Faculty WAR packaging passed. No schema migration was required.
- Live PostgreSQL/API management checks passed faculty-only authorization, CSRF, bounded pagination, company creation/duplicates/status/revocation, student create/read/update/delete/login, duplicate rejection, and retained-history deletion protection.
- CSV checks passed atomic rejection for invalid rows, in-file duplicates and existing conflicts, plus successful UTF-8 BOM and quoted-field imports. Temporary test accounts were cleaned up.
- Chromium passed actual faculty forms for company creation/status changes and company-session revocation, student CRUD, history conflict display, failed import with row errors and successful import. The mobile table uses an internal horizontal scroll region; student-list screenshots were inspected at 390-by-844.
- Existing authentication, JSP session-isolation/CSRF and foundation integration scripts remain passing.
- Real mobile-device and HTTPS testing remain pending. CSV imports accept at most 100 data records / 1 MiB by default; the portal container has a 1 MiB hard upload ceiling. These are implementation defaults, not additional course requirements.

## Internship management and RSS verification — 2026-11-19

- Backend packaging passed all 37 tests: 20 existing tests plus ten internship-service, three RSS writer and four HTTP/security tests. Both JSP WAR packages passed their builds. No schema migration was required.
- Live PostgreSQL/API checks passed company ownership isolation, validation, create/read/update/delete, revision conflicts, retained-history deletion protection, faculty visibility and public eligibility. Deactivating a company removes its advertisements from public details and RSS.
- RSS was parsed as RSS 2.0 XML, with working public detail links, valid publication dates and safe escaping of HTML/XML special characters. Draft, closed, archived, ended and inactive-company records are excluded.
- Chromium passed company draft creation and details, publishing, two-tab stale-edit conflict/reload, closing and deletion, faculty read-only draft visibility, literal rendering of user-supplied markup and mobile layouts at 390-by-844. Company detail and faculty list screenshots were inspected.
- Existing authentication, faculty account-management and foundation integration checks remain passing. Temporary companies, advertisements and test technologies were cleaned up.
- RSS item links currently expose public JSON advertisement details; the student detail page belongs to milestone 6. Physical mobile-device and HTTPS checks remain pending. The configurable feed cap defaults to 50 available records.

Next step after review: milestone 5, Europass CV sections, photo upload and PDF generation.

## CV and PDF verification — 2026-11-19

- Backend packaging passed all 58 tests, including CV validation, optimistic writes, application-linked authorization, real HTTP role/CSRF/upload handling, photo decoding/re-encoding and PDF Unicode/photo/pagination checks. Focused PDF tests also passed after the final layout spacing adjustment.
- Angular production build and company WAR packaging passed. Migration V3 successfully upgraded the existing demonstration database; a separate empty-schema startup also applied V1/V2/V3 and verified the backfilled seeded CV fields.
- Live PostgreSQL/API checks passed complete section persistence, registry separation, stale/conflicting saves, PNG/JPEG upload/removal, invalid content and excessive dimensions, metadata stripping, private company access across all application statuses, and PDF downloads with embedded photo and extracted Bosnian Latin/Cyrillic text.
- Actual generated PDFs were rendered and inspected: the regular fixture fits one page; long content continues across three pages with repeat headers and page numbers.
- Chromium passed dynamic section input/save/reload, dirty-form photo protection, upload/removal, two-tab stale edits and explicit reload, saved-preview search, literal text rendering, student/company PDF downloads and mobile layouts at 390-by-844. Preview screenshots were inspected.
- Existing authentication, faculty account management, internship/RSS and foundation integration checks remain passing. All temporary accounts/application fixtures and the migration-probe schema were removed.
- CV exports are a local Europass-style implementation, with no external Europass service integration. Unsupported font glyphs use a fallback marker. Real mobile-device/HTTPS testing remains pending. Applicant listing is read-only; applying and decisions belong to milestone 6.

Next step after review: milestone 6, student internship search/filtering, application history and company decisions.

## Catalog and application verification — 2026-11-21

- All 72 backend tests passed: 58 existing tests and 14 application service/real HTTP tests. The HTTP suite mocks repositories/services; actual persistence and concurrency were verified separately against local PostgreSQL. Backend packaging, the Angular production build and company WAR packaging passed.
- Live catalog checks passed availability, title search with literal wildcard/backslash characters, company/technology filtering, bounded pagination, invalid input, session-derived identity, role boundaries and CSRF. Two independent sessions submitting together produced one created application and one conflict.
- Live decision checks passed own-company access, foreign-company rejection, pending-only transitions, competing decisions with exactly one successful result, decision timestamps and conflict on repeat requests. History retained pending, accepted and rejected applications after advertisement closure and company deactivation, with student ownership isolation.
- Chromium passed actual search/filter/pagination and reload/back query state, separate internship detail, submission, two-tab duplicate conflicts, company CV review and accept/reject forms, portal CSRF rejection and stale decisions. Closed/inactive history remained readable and searchable. Layouts were checked at 390-by-844 with no page overflow or browser runtime errors; catalog, history and company screenshots were inspected.
- Existing authentication/session, faculty administration/CSV, internship/RSS, CV/photo/PDF and foundation integration scripts passed. Migration V4 upgraded the existing database; empty-schema V1/V2/V3/V4 startup also passed. A regression run was interrupted by a local backend SIGTERM; the backend was restarted and all interrupted checks passed. Temporary accounts, advertisements and migration schemas were cleaned up.
- Final company decisions, a single application per student/internship, no CV prerequisite and current saved CV/current advertisement views are documented implementation choices. Withdrawal, decision reversal and immutable submission snapshots are not included. Real mobile-device and HTTPS deployment checks remain pending.

Next step after review: milestone 7, weekly diaries, company feedback, faculty grades and company password changes.

## Practice tracking and password verification — 2026-11-23

- Final backend packaging passed all 97 tests: 72 existing tests, 17 tracking service/real HTTP tests and eight password service/HTTP tests. Decimal JSON grades/revisions are rejected instead of truncated. The HTTP suites mock domain services/repositories; persistence and concurrent requests were verified separately against local PostgreSQL. Angular production build and both JSP WAR packages passed; the company WAR was rebuilt after final password validation changes.
- Live tracking checks passed accepted-only ownership, Monday/overlapping-period validation, required/bounded activities, literal activity search, pagination, role/CSRF isolation, competing updates and delete/recreate revision protection. Separate company/faculty evaluation creation, stale conflicts, grade bounds and closed/inactive retention passed.
- Password checks passed current-password verification, UTF-8 byte limits, private/redacted responses and request logging, persisted hash/version changes, current-session invalidation, revocation of independent existing sessions, old-password rejection and fresh new-password login.
- Chromium passed actual student diary create/edit/delete, search/pagination/reload/back query state and preserved stale drafts; company/faculty diary review, independent evaluations and stale evaluation forms; portal CSRF rejection; password confirmation, nonblank/byte limits, blank error-state fields and session revocation. Mobile layouts at 390-by-844 had no page overflow or runtime errors. Screenshots from all three portals were inspected. The browser workflow passed again after the final password-form validation update.
- Existing authentication/session, faculty administration/CSV, internship/RSS, CV/photo/PDF, application and foundation integration checks passed. Migration V5 upgraded the existing database and empty-schema V1–V5 startup passed. Temporary fixture accounts, applications, diaries, evaluations and probe schemas were removed.
- Accepted-only tracking, Monday-starting overlapping weeks and the configurable default grade scale 1–10 are implementation choices. Future weeks are allowed, and diary/evaluation records remain editable; no practice-finalization state is implemented. Real mobile-device and HTTPS deployment checks remain pending.

Next step after review: milestone 8, a verified free AI API, validated compatibility scores/explanations and up to five recommendation cards.

## Recommendation verification — 2026-11-23/24

- Current backend test reports contain 130 passing tests: 97 existing tests and 33 recommendation tests (19 service/snapshot/HTTP and 14 fixture-provider HTTP tests). The initial new HTTP test had a Mockito restubbing error; the corrected focused suite and backend packaging passed. Final provider tests include the credential-format privacy update. Angular production build passed without new dependencies.
- Live PostgreSQL with an explicit local HTTP model fixture passed complete-catalog batching, profile-field minimization, complete-vector validation, top-five-before-search ranking, pagination, cache reuse, CV/catalog invalidation, ownership/CSRF, concurrent-generation rejection and atomic persistence. Quota, authorization, malformed/incomplete/duplicate/unknown scores, oversized responses, later-batch failure and timeout cases passed without partial runs or upstream diagnostics escaping.
- Chromium passed saved-CV gating, one automatic generation attempt, cards and match estimates, title search, pagination/reload/back navigation, cache reuse, escaped text, quota countdown/retry and malformed-response recovery at 390-by-844. Card and quota screenshots were inspected. These results use clearly named local fixtures, not real AI output.
- Authentication/session, faculty administration/CSV, internship/RSS, CV/photo/PDF and application regressions passed. Practice tracking, foundation and empty-schema V1–V6 verification also passed on 2026-11-24. Temporary records and probe schemas were removed. The private local AI configuration and workflow instructions remain excluded from Git.
- Live Groq acceptance passed on 2026-11-24 using openai/gpt-oss-20b: the backend sent all three demonstration advertisements and received complete validated scores/explanations, stored all three and served repeated requests from the same cache. Provider headers reported request/token limits of 1000/8000 and remaining capacity. No billing settings or payment methods were modified. Gemini/Ollama remain protocol-tested alternatives; no local model was downloaded.
- Visual review of the first real response found that skills with empty descriptions were incorrectly treated as missing. The system prompt now explicitly treats every listed skill as asserted evidence; prompt version 2 invalidates older caches. All 33 recommendation/provider tests and backend packaging passed after this change. A fresh real response correctly recognized Java, SQL and TypeScript, and final Chromium checks passed actual cards at 390-by-844. AI scores remain estimates, not guaranteed factual assessments.
- The actual Groq demonstration results are retained for trying the portal. The key is excluded from Git and was never printed. Real mobile-device and HTTPS checks remain pending.

Milestone 9 was approved after the recommendation pull request was merged.


## Final validation and submission verification — 2026-11-24

- All four application builds passed. Maven verification passed 130 backend tests with zero errors/failures/skips, and the Angular production build passed after `npm ci`.
- `verify-release.py --browser` passed all 15 sequential checks: nine live API/database/isolated-provider/startup checks and six Chromium workflows covering authentication, faculty administration/CSV, advertisements/RSS, CV/photo/PDF, applications and diaries/evaluations/passwords. Temporary records were removed. Narrow-screen screenshots from the three portals were inspected.
- The separate recommendation browser fixture passed automatic generation, cards, search/pagination/navigation, cache reuse, quota countdown/retry and malformed-response recovery. Regression checks used disabled AI or explicit local model fixtures and did not consume external-provider quota. The previous real Groq acceptance remains recorded above; no new live provider call was needed for this milestone.
- Development-only migration V7 adds two labeled synthetic diary weeks and independent company/faculty feedback/grades for the accepted demo placement. Existing student work and evaluations are preserved. The seeded diary and both evaluations also rendered successfully in all three portals at 390-by-844 without page overflow or runtime errors. Empty-schema checks passed development V1–V7, seed preservation on a used fixture and non-development schema-only V1/V3–V6 without demonstration accounts/data or custom database routines/triggers.
- A source ZIP exported 226 committed files, excluding local properties, workflow instructions, Git metadata, dependencies and generated output. Archive contents and executable script modes were checked, along with absence of actual Groq/Gemini key formats and unwanted attribution. The exporter writes a SHA-256 companion file and does not overwrite existing output.
- The archive was extracted outside the working repository. `mvn clean verify` passed all modules and 130 tests; independent `npm ci` and Angular production build passed. The extracted backend also passed development/schema-only startup checks against isolated empty PostgreSQL schemas. Existing dependency caches and local database infrastructure were reused. Docker installed through Snap could not see the initial `/tmp` extraction; moving it under the home directory resolved that environment restriction, now documented. The failed probe schema was removed.
- Updated README, architecture and project map describe implemented behavior. The submission guide includes startup, role demonstrations, packaging and troubleshooting; the requirements matrix maps the assignment and clarifications to code/checks. Versioned SQL and the relationship diagram provide the data model, and dev migrations provide test data.
- Physical-device and HTTPS deployment checks remain unperformed. Local Chromium at 390-by-844 verifies responsive behavior rather than a physical phone. Sessions remain in memory; AI generation coordination targets one backend process. These limits and demo-date expiry are documented for submission.

Review milestone 9 before final handoff. A presentation/localization follow-up was subsequently approved on 2026-11-27.


## Plain Serbian interface verification — 2026-11-27

- Implemented the approved follow-up: compact white/gray layouts, ordinary headings/links, retained login boxes and removal of welcome/promotional text and decorative elements. Application-controlled text uses Serbian Latin in the Ijekavian dialect. The detailed change list is in `docs/interface-changes.md`.
- Localized all three portals, validation/error/success text, displayed role/status/type labels, dates, PDF section/page labels and RSS metadata. Protocol fields, enum values, identifiers and account names remain unchanged. Custom Serbian photo/CSV pickers and native-validation messages avoid English browser-control captions; JSP error pages use safe Serbian text.
- Backend Maven verification passed all 130 tests with no failures/errors/skips; Angular production build and both JSP WAR packages passed. Runtime visual review caught and corrected UTF-8 decoding in shared JSP header fragments; the WARs were rebuilt and rendered headers checked again.
- All nine API/database/fixture/startup checks and six browser workflows passed. The separate recommendation browser fixture also passed cards, search/pagination/navigation, cache reuse, quota countdown/retry and invalid-response handling. Existing browser assertions were adapted to translated controls, duplicate navigation links and count labels without removing the underlying workflow checks. Test-only Python/Playwright packages were reinstalled outside the repository after temporary directories had been cleared; interrupted checks were resumed.
- Development-only V8 translates unchanged demo content and increments affected revisions. Empty-schema development V1–V8 and schema-only production V1/V3–V6 startup passed. Localization checks verified translated records, preserved user edits and repeat-run stability. Existing independently created advertisements are retained.
- Live Groq acceptance with prompt version 3 returned complete results for all four current advertisements and displayed Serbian Latin explanations; reload reused the stored run without another POST. One explanation used the Ekavian word `uvek`. The user explicitly accepted Ekavian wording for Groq output, so no additional inference or normalization is required. Application-controlled copy remains Ijekavian. A stricter prompt experiment was discarded; the final prompt version remains 3.
- Mobile screenshots at 390-by-844 and a 1366-by-800 student view were reviewed; login boxes, plain pages, localized fields/cards and UTF-8 text rendered correctly. Real-device and HTTPS deployment testing remain unperformed.
- Changes are prepared locally on `feature/serbian-interface`. No new source ZIP is prepared, following the user's explicit instruction. No push or publication is included in this follow-up.

Review the interface follow-up before further changes.


## Expanded demo scenario verification — 2026-11-27

- Removed the remaining visible application wordmarks from all three portals, including login/error headers and the student footer. Plain portal labels/navigation remain; browser document titles retain the application name.
- Development-only Java migration V9 loads four active companies with six advertisements each, twelve structured student CVs and two demonstration JPEGs. Six profiles use each image. The public demo bundles generated abstract avatars. Existing edited records, advertisements, applications, diaries/evaluations and photographs are preserved. River Labs retains its identifiers under the active `company.river` account; negative authentication checks now create a genuinely inactive temporary company.
- The populated working database contains 4 companies, 24 advertisements, 12 students, 17 accounts, 37 applications and 12 photographs. Applicant counts are 0 on five advertisements, 1 on seven, 2 on six and 3 on six. Status totals are 13 pending, 12 accepted and 12 rejected. The extra retained application comes from existing user history rather than a deleted/replaced fixture.
- `docs/examples/students.csv` lists eleven new preloaded students; the existing Ana account makes twelve. The separate `students-import.csv` contains three additional unseeded accounts. Its exact UTF-8 bytes were imported through the faculty API, all three accounts signed in successfully and the test-created rows were removed through the API. A copy is ready in the user's Windows Downloads directory.
- Maven verification passed all 130 tests and all Java modules. Angular production build and both WAR packages passed. V9 applied successfully to the existing database. Isolated empty-schema development V1–V9 startup reproduced four companies/24 advertisements/12 CVs/photos and 0–3 applicant counts; schema-only non-development startup remained free of demo data and custom database routines/triggers. Existing localization/tracking preservation probes passed.
- All sixteen release checks passed: ten API/database/scenario/provider/startup checks and six browser workflows. The faculty browser check was adapted to traverse pagination when new students appear beyond the first ten rows; its original CRUD, history protection and CSV assertions remain. Live scenario checks verified every student's exact photo assignment, private company CV/photo/PDF access and rejection of foreign-company requests. Temporary verification records and probe schemas were cleaned up.
- Actual narrow-screen review covers both provided profile pictures, the four-company list, six advertisements, a three-applicant list, authorized company photo viewing and the prepared CSV control. Logo absence and UTF-8 display are checked. AI regression uses the explicit local model fixture; no external inference or paid service was needed for this data follow-up.
- Changes are prepared locally on `feature/demo-catalog`. No push, publication or ZIP preparation is included. Existing persistent data remains available for the demonstration.

Review the expanded scenario before further changes.


## Interface readability refinement — 2026-11-27

- Approved moderate visual refinement across all three portals: muted blue-gray palette, white surfaces, modest rounded borders/shadows, clearer labels/fields, primary/secondary/destructive button distinction, table stripes/hover and unbroken column headings. Login boxes and ordinary-sized headings remain; logos, welcome copy and promotional introductions are not reintroduced.
- Home links use compact utility tiles. Angular navigation now highlights the active route with `aria-current`; CV edit and preview links remain distinct. Forms, tables, CV previews, diaries and recommendation cards share the updated spacing and colors. All interface text remains Serbian Latin Ijekavian.
- Angular production build and both JSP WAR builds passed. Chromium authentication checks passed all three portals, including invalid credentials, reload/logout, guest redirects and 390-by-844 layouts. Read-only visual checks passed login/home pages at 1366-by-900 and 390-by-844, plus catalog, CV/photo, faculty tables/forms and company tables/forms. Active navigation and absence of page overflow, broken UTF-8 and browser runtime errors were checked. Screenshots were inspected; column headings were kept on one line for readability.
- Changes are confined to presentation and Angular active-navigation directives; backend behavior and stored data were not changed. Existing running local services were reused and the rebuilt WARs applied to Tomcat. No external AI requests, publication or ZIP preparation were required. Physical-device and HTTPS checks remain outside this local review.
- Prepared locally on `feature/interface-polish`; review before further changes.

## Recommendation demo and documentation verification — 2026-12-04

- `mvn verify` passed all 130 tests and built both JSP WARs. `npm ci` and the Angular production build passed. npm reported 12 advisories in the full dependency tree and zero in its production-only audit.
- PostgreSQL and the simulated provider passed full-catalog batching, ranking, cache reuse, source invalidation and atomic failure handling. Chromium passed the recommendation workflow at a mobile viewport and authentication across all three portals. The separate scripted demo produced five cards in two pages, with the Angular listing at 96% and six local provider batches on initial generation. Reload reused the saved run. The README screenshot comes from this local demo.
- Fresh development and non-development migrations passed. The foundation check expected 17 accounts and found 20 in the existing database. Its checks passed when the same backend, portals and SQL assertions were scoped to the isolated seeded schema.
- Live Groq with `openai/gpt-oss-20b` scored the same full catalog of 24 synthetic ads for each of six synthetic CVs. Every run completed and was reused on a repeated generation request. Five predefined comparisons passed and one tied. [Scenarios and results](recommendation-evaluation.md)
- The deliverable consists of documentation, a screenshot and a scripted mode in the existing local provider fixture. No application code or dependencies changed.
