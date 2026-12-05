# Project map

## Directories and documentation

- `backend/` — Spring Boot REST backend and database integration.
- `student-web/` — Angular student portal.
- `faculty-web/` — Servlet/JSP Model 2 faculty portal.
- `company-web/` — Servlet/JSP company portal.
- `config/` — local service configuration and deployment support.
- `scripts/` — project utility scripts.
- `docs/requirements.md` — assignment requirements and implemented workflow choices.
- `docs/architecture.md` — component boundaries and data-model overview.
- `docs/plan.md` — milestones, status and open decisions.
- `docs/local-demonstration.md` — clean setup, role walkthroughs, provider configuration and verification.
- `docs/recommendation-evaluation.md` — synthetic CV comparisons, scoring criteria and live-model results.
- `docs/requirements-coverage.md` — requirements mapped to implementation and verification entry points.
- `scripts/verify-release.py` — sequential API/database regression runner, with optional portal browser checks.

## Implemented capabilities

Authentication, account management, advertisements/RSS, CV/PDF, internship applications, practice tracking and recommendations have corresponding implementation sections below. Consult the milestone plan for current implementation, verification and review status.

## Important foundation files

| File or class | Responsibility |
| --- | --- |
| `pom.xml` | Maven reactor for all Java modules and common build settings. |
| `compose.yaml` | Local PostgreSQL and Tomcat services, persistent database volume and loopback port mappings. |
| `backend/.../InternHubApplication.java` | Starts the Spring Boot application. |
| `backend/.../system/SystemStatusController.java` | Checks a real database connection and returns a public service status; hides connection failure details. |
| `backend/src/main/resources/application.properties` | Backend defaults and optional local property overrides. |
| `backend/src/main/resources/application-dev.properties` | Enables development-only demonstration data. |
| `backend/src/main/resources/db/migration/V1__create_initial_schema.sql` | Authoritative initial tables, foreign keys, unique and check constraints. |
| `backend/src/main/resources/db/devdata/V2__insert_demo_data.sql` | Synthetic accounts, CV, internships and applications for local development. |
| `backend/.../SystemStatusControllerTest.java` | Verifies successful status and safe handling of database failures. |
| `student-web/src/main.ts` | Bootstraps the standalone Angular application and HttpClient. |
| `student-web/src/app/app.component.ts` | Hosts common navigation and the active Angular route. |
| `student-web/proxy.conf.json` | Forwards development API requests to the backend. |
| `faculty-web/.../HomeServlet.java`, `company-web/.../HomeServlet.java` | Model 2 controllers: obtain status and forward to a protected JSP view. |
| `faculty-web/.../BackendStatusClient.java`, `company-web/.../BackendStatusClient.java` | Read property configuration and call backend REST with bounded timeouts. |
| `*/src/main/webapp/WEB-INF/views/home.jsp` | Render server-provided portal data using escaped JSTL expressions. |
| `scripts/run-backend.sh`, `scripts/run-student.sh` | Start applications from consistent working directories. |
| `scripts/verify-foundation.py` | Exercise live portal integration, migrations, fixtures and database constraints. |

Ellipses in Java paths represent the normal `src/main/java/com/internhub` or `src/test/java/com/internhub` package path. Each domain package keeps its REST controllers, services and JDBC repositories together.

## Authentication files

- `backend/.../auth/AccountRepository.java` reads accounts using parameterized JDBC queries.
- `AccountPrincipal.java` and `Role.java` represent the safe public identity and allowed roles.
- `AuthenticationService.java` checks credentials, role and active status with BCrypt.
- `AuthenticationController.java` exposes CSRF, login and current-user endpoints and saves authenticated sessions.
- `SecurityConfiguration.java` defines access rules, logout, CSRF and session handling.
- `AccountStatusFilter.java` rejects and invalidates sessions after account revocation or identity changes.
- `SecurityErrors.java` provides consistent public error responses; `DashboardController.java` exposes role-protected workspace endpoints.
- Each JSP portal adds `BackendAuthClient`, `PortalSecurity`, `AuthFilter`, `LoginServlet` and `LogoutServlet` for session-scoped REST access, form protection and login routing.
- Angular `auth.service.ts`, `auth.guard.ts`, `login.component.ts` and `dashboard.component.ts` provide session restoration, protected navigation and the sign-in/sign-out UI.
- `scripts/verify-authentication.py` checks real backend sessions and database-driven revocation. `scripts/verify-authentication-browser.mjs` checks login flows in all three portals with Chromium.

## Faculty management files

- `backend/.../faculty/FacultyController.java` exposes company and student administration endpoints, including multipart CSV import.
- `FacultyModels.java` defines paginated public records and password-redacted creation requests.
- `FacultyValidation.java` validates fields before persistence; `StudentCsvReader.java` parses bounded UTF-8 CSV uploads and reports safe row errors.
- `FacultyService.java` coordinates account/profile transactions, duplicate checks, history-preserving deletion and atomic import.
- `FacultyRepository.java` executes parameterized JDBC queries, bounded pagination and bulk duplicate lookups.
- `FacultyErrors.java` and `FacultyException.java` provide public validation/conflict/not-found errors without exposing database internals.
- Faculty `ManagementServlet.java` handles administration forms and tables. `BackendAuthClient.java` provides session-scoped JSON and multipart REST requests.
- Faculty `form.jsp`, `list.jsp`, `import.jsp`, `error.jsp` and `header.jspf` provide escaped, consistent administration views.
- `docs/examples/students-import.csv` provides three unseeded accounts for CSV import; `students.csv` lists already seeded students. `scripts/verify-faculty-management.py` and `scripts/verify-faculty-browser.mjs` exercise API/database and browser workflows using temporary records.

## Internship management and RSS files

- `backend/.../internships/InternshipModels.java` defines advertisement records, statuses, paginated responses and revision-bearing write requests.
- `InternshipValidation.java` validates dates, text, technology names and revisions. `InternshipService.java` coordinates ownership, transactional changes and availability.
- `InternshipRepository.java` performs scoped JDBC queries, revision checks and shared technology associations.
- `CompanyInternshipController.java`, `FacultyInternshipController.java` and `PublicInternshipController.java` expose company CRUD, faculty read-only and public eligible-detail endpoints respectively.
- `InternshipConfiguration.java` defines the configured business clock. `RssController.java` serves the public feed; `RssWriter.java` creates XML with separate HTML/XML escaping and RSS metadata. `InternshipErrors.java` and `InternshipException.java` provide safe validation, ownership, stale-version and retained-history errors.
- Each JSP portal's `InternshipServlet.java` renders the applicable internship pages through its existing authenticated backend client. Company forms handle creation, stale-edit conflicts, status changes and confirmed deletion; faculty views are read-only.
- `scripts/verify-internships.py` checks ownership, data changes and RSS against PostgreSQL. `scripts/verify-internships-browser.mjs` exercises actual company forms and faculty views with temporary records.

## CV and PDF files

- `backend/.../cv/CvModels.java` defines the saved CV, section records, revision-bearing input, photograph and candidate responses.
- `CvRepository.java` reads and writes the private CV tables and checks company-to-application ownership. `CvService.java` applies revision checks and transactional section/photo changes.
- `CvValidation.java` validates bounded sections, dates and text; `CvPhotoSanitizer.java` verifies image dimensions/content and re-encodes JPEG/PNG without original metadata.
- `StudentCvController.java` exposes owned student CV/photo operations; company CV endpoints expose authorized candidate data. `CvErrors.java`, `CvException.java` and `CvResponses.java` provide safe private responses.
- `cv/pdf/CvPdfRenderer.java` lays out the saved data, optional portrait and paginated text using embedded fonts. `CvPdfController.java` exposes authorized student and company downloads within one database snapshot.
- `db/migration/V3__extend_cv_profiles.sql` backfills CV identity fields and adds education/training classification.
- `resources/fonts/` contains the DejaVu font files and their redistribution license.
- Angular `cv.component.ts` / `cv.component.html` implement dynamic reactive forms, saved preview, text search, photo changes and PDF download.
- Company `CandidateServlet.java`, `candidates.jsp` and `candidate-cv.jsp` provide the applicant entry point, escaped CV display, authorized binary proxies and pending-application decisions.
- `scripts/verify-cv.py` and `scripts/verify-cv-browser.mjs` exercise API/PDF and browser workflows using temporary fixture records.

## Catalog and application files

- `backend/.../applications/ApplicationModels.java` defines catalog rows, filter options, application records, statuses and paginated results.
- `ApplicationRepository.java` performs parameterized literal title searches, company/technology filtering, private history reads and row-locked mutations. `ApplicationService.java` coordinates availability, authenticated ownership, one-application uniqueness and final company decisions.
- `StudentApplicationController.java` exposes catalog/filter/detail, submission and retained-history endpoints. `CompanyApplicationController.java` exposes the decision endpoint. `ApplicationException.java`, `ApplicationErrors.java` and `ApplicationResponses.java` provide safe private responses.
- `db/migration/V4__index_application_history.sql` supports student history ordering without changing existing application records.
- Angular `internship.models.ts` defines API response types. `internship-list.component.ts` / `.html` implement catalog/history tables with URL-based search, filters and pagination. `internship-detail.component.ts` / `.html` implement available-advertisement details, application submission and historical application details.
- Company `CandidateServlet.java` and `candidates.jsp` add CSRF-protected accept/reject forms, redirect-after-submit and readable stale-decision messages.
- `ApplicationServiceTest.java` and `ApplicationHttpTest.java` cover business and servlet/security boundaries. `scripts/verify-applications.py` checks real PostgreSQL behavior and concurrent requests; `scripts/verify-applications-browser.mjs` checks the complete mobile browser workflow.

## Practice tracking and password files

- `backend/.../tracking/TrackingModels.java` defines placements, entries, separate evaluations, write revisions and pages. `TrackingRepository.java` implements role-scoped reads, literal searches and revision-checked SQL writes; `TrackingService.java` validates accepted ownership, weekly periods, text and grades within transactions.
- `TrackingController.java` exposes the three role-specific tracking APIs. `TrackingException.java`, `TrackingErrors.java` and `TrackingResponses.java` provide safe private responses. `TrackingServiceTest.java` and `TrackingHttpTest.java` cover business and HTTP/security boundaries.
- `backend/.../auth/PasswordChangeService.java` checks the current password and changes the hash/version atomically. `CompanyPasswordController.java` exposes the CSRF-protected change and ends the current session. `AccountPrincipal.java`, `AuthenticationService.java`, `AccountRepository.java` and `AccountStatusFilter.java` carry and validate private credential versions. Password service/HTTP tests cover validation, redaction, role/CSRF checks and session revocation.
- `db/migration/V5__extend_practice_tracking.sql` preserves existing data while adding credential/record revisions and the persistent diary counter.
- `db/devdata/V7__complete_demo_tracking.sql` supplies labeled synthetic weekly entries and independent evaluations for the accepted demo placement without replacing existing records.
- Angular `practice.models.ts`, `practice-list.component.ts` / `.html` and `practice-detail.component.ts` / `.html` implement accepted placements, searchable paginated diary forms, draft-preserving conflicts and separate feedback panels.
- Both JSP portals add `PracticeServlet.java`, `practice-list.jsp` and `practice-detail.jsp` for diary review and their own evaluation forms. Company `PasswordServlet.java`, `password.jsp` and `assets/password.js` implement password confirmation, bounded input and a fresh sign-in after success.
- `scripts/verify-tracking.py` exercises actual PostgreSQL persistence, competing changes, delete/recreate protection, access rules and credential revocation. `scripts/verify-tracking-browser.mjs` exercises actual forms and mobile layouts across all three portals.

## Recommendation files

- `backend/.../recommendations/AiScorer.java` defines the model input/output boundary. `RecommendationCvText.java` builds the relevant textual profile; `RecommendationFingerprint.java` identifies catalog/provider/prompt changes.
- `RecommendationRepository.java` reads the complete bounded catalog and stores complete runs. `RecommendationSnapshots.java` handles short source/persistence transactions. `RecommendationService.java` manages current state, generation concurrency, vector validation, top-five ranking, search and pagination.
- `StudentRecommendationController.java`, `RecommendationModels.java`, `RecommendationErrors.java` and `RecommendationException.java` expose private state and safe failures.
- `recommendations/ai/AiSettings.java` and `AiConfiguration.java` bind private provider configuration. `AiProtocol.java` plans full batches, builds structured schemas and validates responses. `ProviderAiScorer.java` handles bounded HTTP, retries, quotas and deadlines for Groq, Gemini and Ollama.
- `db/migration/V6__index_recommendation_cache.sql` adds unique cache identity over the existing recommendation tables.
- Angular `recommendation.models.ts` and `recommendations.component.ts` / `.html` implement automatic generation, ranked cards, search/pagination, quota countdowns and retry states. Internship details preserve the return link to recommendations.
- Recommendation service/snapshot/HTTP tests and `ai/ProviderAiScorerTest.java` cover business/security and fixture-provider behavior. `scripts/recommendation_test_support.py`, `verify-recommendations.py` and `verify-recommendations-browser.mjs` provide explicit local fixture integration checks. A real provider check is a separate acceptance requirement.


## Serbian interface files

- `student-web/src/app/ui-labels.ts` maps wire application statuses to Serbian labels; `main.ts` registers the Serbian Latin date locale.
- Each JSP portal adds `PortalDisplay.java` and `WEB-INF/display.tld` for display-only date formatting, `assets/validation.js` for Serbian native validation and `views/http-error.jsp` for safe HTTP error pages.
- `db/devdata/V8__localize_demo_content.sql` localizes unchanged demonstration text while retaining user edits and revisions.
- `docs/interface-changes.md` lists the approved copy, layout and localization changes.


## Expanded demo scenario

- `backend/src/main/java/db/devdata/V9__expand_demo_scenario.java` loads development-only company, internship, student, CV/photo and application fixtures.
- `backend/src/main/resources/demo/scenario.json` defines the four companies and twelve student profiles; `demo/photos/` holds the generated abstract avatars.
- `docs/demo-data.md` describes account credentials, photo mapping and the distinction between import-ready and preloaded CSV rows.
