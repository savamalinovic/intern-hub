# Architecture

## Components

- **Backend:** Java 21, Spring Boot REST and Maven. It owns business rules, validation, authorization, persistence, RSS, PDF and AI integration.
- **Student portal:** Angular 21 with standalone components, served locally on port 4200, calling the backend REST API.
- **Faculty portal:** plain Servlet 6 and JSP with JSTL 3, following Model 2. Controllers call backend REST services and forward to JSP views.
- **Company portal:** plain Servlet 6 and JSP with JSTL 3. Controllers call backend REST services and forward to JSP views.
- **Database:** one PostgreSQL instance, accessed only by the backend. PostgreSQL and Tomcat run through Docker Compose; Tomcat 10.1 hosts the WARs at `/faculty` and `/company` on port 8081. The backend listens locally on port 8080.

The three portals never connect directly to PostgreSQL. The backend must enforce role and ownership checks independently of portal controls. Database constraints protect data integrity, but database functions, procedures, and triggers are prohibited. Configuration uses `.properties` files; local secrets and API keys are ignored by version control.

## Data model overview

The model below describes the implemented relationships. Faculty users are accounts with the `FACULTY` role; no separate faculty-organization table is required. SQL migrations are the authoritative definition of attributes, optionality and constraints.

```mermaid
erDiagram
    user_accounts ||--o| students : identifies
    user_accounts ||--o| companies : identifies
    students ||--o| cv_profiles : owns
    cv_profiles ||--o{ cv_education : contains
    cv_profiles ||--o{ cv_experience : contains
    cv_profiles ||--o{ cv_interests : contains
    cv_profiles ||--o{ cv_skills : has
    skills ||--o{ cv_skills : classifies
    companies ||--o{ internships : offers
    internships ||--o{ internship_technologies : uses
    technologies ||--o{ internship_technologies : classifies
    students ||--o{ applications : submits
    internships ||--o{ applications : receives
    applications ||--o{ weekly_entries : records
    applications ||--o| company_evaluations : receives
    applications ||--o| faculty_evaluations : receives
    students ||--o{ recommendation_runs : requests
    recommendation_runs ||--o{ recommendation_items : contains
    internships ||--o{ recommendation_items : ranks
```

## Integration decisions

RSS is served by the backend. The recommendation integration sends a textual CV and descriptions of all internships to a configurable free AI API, validates scores and explanations, and ranks available internships for the student. Requests are split into complete batches within provider limits. Groq, Gemini and local Ollama transports are implemented; actual Groq access was verified on 2026-11-24, separately from local protocol fixtures. Free access and quota depend on the configured account; a consumer Gemini subscription does not itself provide API quota. AI credentials belong in ignored local configuration.

Authentication, administration, advertisements, CV/PDF, applications, practice tracking and recommendations are implemented. Verification evidence and remaining deployment checks are tracked in the [milestone plan](plan.md).

## Authentication and authorization

Spring Security stores authentication in an HTTP session, with a configurable 30-minute inactivity timeout. The backend cookie is `INTERNHUBSESSION`, HttpOnly and SameSite=Lax. Local HTTP development does not set Secure; enable it when serving through HTTPS. Passwords are checked using BCrypt and never returned to clients. Login requests include the expected portal role, so valid credentials for a different portal are rejected.

`GET /api/auth/csrf` returns a session-bound token and its header name. Clients send that header for `POST /api/auth/login` and `POST /api/auth/logout`. Successful login rotates the session identifier and CSRF token. `GET /api/auth/me` restores the current identity. Separate role-protected dashboard endpoints exercise backend authorization. All other routes are denied unless explicitly configured.

The Angular guard restores the session before opening the student dashboard. JSP portals keep a separate backend HTTP client and cookie store inside each portal session; credentials and backend cookies are never placed in rendered HTML. Portal forms have their own CSRF tokens, and each protected page revalidates its identity through the backend. The backend checks the account's active flag and role on authenticated requests; revocation invalidates the existing session.

Username input is bounded to 100 characters. Password input is bounded to 128 characters and 72 UTF-8 bytes, matching BCrypt's input bound. Company password changes recheck the current password under an account lock, replace its BCrypt hash and increment a persistent credential version. Session principals carry that version privately; identity responses omit it. Revalidation rejects sessions with an older version, including a login that raced a password change. The successful change invalidates the current backend/portal sessions and requires a new sign-in. Already executing requests are not forcibly interrupted.

## Faculty account management

Faculty management remains a Servlet/JSP Model 2 workflow. Controllers validate form shape and local CSRF tokens, call REST using the current portal session, and forward escaped view data or redirect after success. The backend authorizes all faculty endpoints independently of the UI. Student and company tables use bounded, stable pagination; no faculty search UI is required.

Creating an account and its student or company profile is one transaction. Database uniqueness constraints resolve concurrent duplicate creation, with a safe conflict response. Student deletion preserves referenced internship and recommendation history; unreferenced student/CV/account deletion is atomic. Company activation changes the existing account flag and reuses authentication revalidation for session revocation.

CSV parsing follows RFC 4180 with UTF-8 and optional BOM. The import validates all rows and both in-file and existing-data duplicates before hashing credentials or inserting accounts. A valid batch is committed as one transaction. Runtime file, record and paging limits are properties; imports have a longer configurable portal-to-backend timeout because BCrypt hashing runs for each account. Responses never include passwords, hashes or database error text.

## Internship management and public feed

The company API derives ownership from the authenticated account's company profile. Client-submitted company identifiers never assign ownership. Company endpoints list, read, create and change only that company's advertisements; faculty endpoints provide a paginated read-only overview of every company and status.

An internship has a title, description, requirements, start/end dates, technologies and one of `DRAFT`, `PUBLISHED`, `CLOSED` or `ARCHIVED`. These statuses are implementation choices built on the existing schema. End date must not precede start date. Company forms default to draft, and technologies reuse shared normalized records by exact trimmed name. Updates carry the version originally loaded by the form; stale versions are rejected with a conflict instead of overwriting newer changes. Changes to internship fields and technology associations commit together.

Advertisements referenced by applications or recommendation history cannot be physically deleted. Closing or archiving retains their data and removes them from public availability. Unreferenced advertisements can be deleted together with their technology associations; shared technology records remain reusable.

Public availability requires a published advertisement, an active company account, and an end date on or after the business date in the configured Europe/Sarajevo time zone. This rule applies consistently to the public detail API and RSS. The public DTO contains advertisement and company-name information, without account credentials, student data or company contact records.

`GET /rss/internships.xml` publishes RSS 2.0 with a configurable bound on recent available advertisements (50 by default). Items are ordered and dated using the stored creation timestamp. Feed item links resolve to working public JSON detail resources under `/api/public/internships/{id}`. The channel website URL and public backend base URL are separately configurable. The assignment does not require an RSS reader.

## CV, photographs and PDF

Each student's faculty registry record remains separate from the editable CV identity and contact fields. A new CV starts with registry defaults and revision zero; saving creates the profile and its sections atomically. Subsequent saves replace bounded section lists under a revision check. Photo changes share the revision counter, so stale forms cannot overwrite a newer CV. Education includes both formal education and training; experience distinguishes work and internships. Entries are read in reverse chronological order.

Migration V3 backfills existing CV identity fields from the student registry and adds education/training classification. Text sections, normalized skills and photo bytes remain in the shared database. Photos are bounded JPEG/PNG uploads: dimensions are inspected before decoding, the image is decoded and re-encoded without original metadata, and both input and stored output sizes are bounded. SVG and other formats are rejected.

Students can read and change only their own CV. Companies can read a CV, photo or PDF only through an existing application to an internship owned by that company, regardless of the application's decision status. The candidate list provides the entry point for CV review and pending-application decisions. Every binary response follows the same authorization checks and is not publicly cached.

The Angular editor uses reactive forms with repeatable education, experience, skill and interest sections. Its separate saved preview supports text search; downloads always contain the complete saved document. Photo controls require a saved CV without pending edits. Company JSP views escape CV text and proxy authorized photo/PDF bytes through the existing server-side session.

PDF generation runs locally with Apache PDFBox and embedded, licensed DejaVu Sans fonts. The Europass-style document uses personal information, education/training, work/internship experience, skills and interests with automatic wrapping and page breaks. Bosnian Latin and Cyrillic text are supported; unavailable font glyphs use a fallback marker while the original database text remains unchanged. The PDF endpoints read CV data and the optional photo in one repeatable-read snapshot.

## Student catalog and applications

The authenticated student catalog uses the same availability rule as RSS: published, active company, and end date not before the configured business date. Catalog rows include existing application identity/status so students can navigate to history instead of submitting again. Company and technology filter options are derived from the available catalog. Search is a bounded, case-insensitive literal title substring; SQL binds every parameter and escapes wildcard characters. Lists use stable pagination, and only the student portal has search controls.

Application ownership comes from the authenticated student profile. The unique student/internship constraint permits one application, initially `PENDING`; duplicate requests return a conflict. Applying does not require a saved CV. Company views use the current saved CV, rather than an application-time snapshot. An application cannot be withdrawn or deleted through this workflow.

Companies may accept or reject only their own pending applications. Final decisions cannot be changed, including by replaying the same request. Transactional row locks and the database uniqueness constraint coordinate competing submissions and decisions. Locks on the company account and internship serialize eligibility checks with company deactivation and advertisement changes. No database function or trigger implements these rules.

Student history is scoped by student identity and retains pending, accepted and rejected applications even after advertisements become unavailable or companies are deactivated. Its detail endpoint reads the retained advertisement directly rather than using the available-catalog endpoint. The document displays current advertisement fields and current availability; it is not an immutable copy of the original advertisement. Application and decision timestamps remain attached to the application. Migration V4 adds an index for each student's ordered history.

Angular catalog/history routes store search, filter and page values in URL query parameters. Company JSP decision forms use portal CSRF protection in addition to the backend session token. Successful decisions redirect to the internship's applicant list; stale decisions display a conflict without replacing the existing result. Private application responses use `Cache-Control: no-store`.

## Weekly diaries and evaluations

Accepted applications identify practice placements. The tracking API scopes students to their own placements, companies to placements for their internships, and faculty to all accepted placements. These checks do not depend on current advertisement availability, so closing or archiving an advertisement leaves diaries readable. Deactivated company sessions are revoked, while students and faculty retain the saved history.

A diary contains at most one entry per application/week. The week starts on Monday and must overlap the current internship date range; activities contain bounded, nonblank text. Students can create, update or delete entries. Companies and faculty have read-only diary access. Student placement lists search titles and diary lists search activities with literal, parameterized matching; all roles use bounded pagination, and only students have search controls.

Writes lock the accepted application and share the internship row lock so its dates stay stable during validation. Each entry write allocates a monotonically increasing revision from its application. Keeping this counter after an entry is deleted prevents an old draft from overwriting a subsequently recreated entry for the same week. Stale changes return a conflict and do not alter the stored text. Angular preserves the draft and offers an explicit reload of the current entry.

Company and faculty evaluations use separate tables and revisions. Company feedback is required and its grade is optional; faculty grade is required and its feedback is optional. The default range is 1–10, with validated property bounds included in the detail response for client validation. Both evaluations remain visible to the student and authorized reviewers. Faculty changes also store the evaluator account. Evaluation forms preserve submitted text after a conflict and require reloading before another save.

Migration V5 adds credential versions, diary/evaluation revisions and the application diary counter, preserving existing rows and backfilling each counter from its highest prior entry revision. No stored procedure, custom database function or trigger implements these rules. Company/faculty Servlet controllers remain the Model 2 boundary between forms and role-scoped REST services; views escape all diary and feedback text.

## AI recommendations

Students read recommendation state through `GET /api/student/recommendations` and request generation through the CSRF-protected `POST` endpoint. Opening the Angular page automatically generates once when its result is missing or stale. Searching and paging use saved results; failures require an explicit retry. Cards show AI estimates, explanations and links to the existing internship/application views.

The source snapshot reads a saved CV and the complete advertisement catalog in a short transaction. Text includes summary, education/training, experience, skills and interests; explicit name, index, contact and photograph fields are omitted. Free-text sections retain their supplied content. All advertisement statuses are scored, including unavailable records, and only currently available advertisements enter the final ranking. More than the configured catalog bound produces an explicit error rather than sampling the catalog.

The configurable provider supports Groq, Gemini's compatible chat API and local Ollama. Requests contain a separate system rubric and JSON data, treating embedded CV/advertisement instructions as untrusted. The rubric weights skills 45%, interests 25%, education/experience 25% and explicit requirements 5%; this is a prompting convention, not a calibrated probability. All batches are planned before the first call, and text that exceeds the selected request bound is rejected without truncation. Request/overall deadlines, output-token and response-byte bounds limit resource use. Only bounded transient retries are permitted; long quota waits are returned to the client with `Retry-After`.

Every result must contain each expected internship ID exactly once, a numeric score in 0–1 and a bounded nonblank explanation. Duplicate/unknown/missing IDs, refusals, truncated output and malformed JSON are rejected. No keyword score replaces a failed model response. Provider diagnostics and credentials are not returned to users. Keys remain in ignored local properties or the environment, and invalid key formatting becomes an unconfigured state without exposing the value.

Successful runs save the complete score vector atomically in the existing recommendation tables. The cache identifies CV revision, provider/model, prompt version and a SHA-256 fingerprint of all catalog fields and availability. Changes to CV/catalog/model invalidate it. The external request runs outside database transactions; sources are checked again before saving and current state is reread afterwards. A nonblocking per-account guard prevents duplicate generation in this single-backend deployment. Migration V6 adds the unique cache index. A future multi-instance deployment would need shared generation coordination.

Available results sort by descending score with stable ID ties and are capped at five before title search or pagination. Matching cache entries remain readable without another provider request. Quota, timeout or validation failures do not replace a previously committed run. Free-tier quotas and model availability depend on the user's actual account; no billing upgrade or paid provider fallback is automated.


## Interface language and presentation

The three portals use Serbian Latin in the Ijekavian dialect and plain, compact layouts. API keys, routes, JSON field names and enum values remain unchanged; displayed labels are localized separately. Angular registers the Serbian Latin locale, and JSP display helpers format dates without changing submitted ISO values. PDF/RSS metadata and public error messages use the same language. The AI prompt requests Serbian Latin Ijekavian explanations; prompt version 3 invalidates earlier English results. Development migration V8 localizes unchanged demo text while preserving user edits and incrementing revisions. [Interface changes](interface-changes.md) records the removed copy and presentation changes.


Development migration V9 is a backend Java migration in the `db/devdata` location. It reads a bundled manifest and original photos, creates the expanded synthetic scenario, and preserves existing history and edited data. Only the backend writes these records; no stored database logic is introduced. [Demo data](demo-data.md) documents the four-company, twenty-four-internship and twelve-student scenario.
