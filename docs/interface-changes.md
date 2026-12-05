# Interface simplification and Serbian localization

Approved follow-up, 2026-11-27: use a plain, functional interface and Serbian Latin in the Ijekavian dialect throughout the three portals. Keep the login form box. Source identifiers, API field names, routes, enum values and technical documentation remain in English.

## Removed copy and decoration

- Student login: removed `Your next chapter starts here.`, `WELCOME BACK`, `Sign in to access your student workspace on InternHub.`, `Enter your student account details to continue.`, the decorative brand icon, sign-in arrow and the routine password byte-limit help paragraph. Validation still enforces the existing limits and explains invalid input.
- All home pages: removed `Welcome, <username>.`, large welcome headings and decorative portal/eyebrow labels. Home pages now use `Početna`, ordinary links and account information.
- Student home: removed `Your student workspace on InternHub.`, `YOUR ACCOUNT`, dashboard card descriptions and the decorative dashboard response message. The redundant request that populated that message was removed; the route guard still restores/revalidates identity through `/api/auth/me`.
- Student feature pages: removed `FOR YOUR NEXT STEP` and introductory promotional descriptions such as `Explore available internships and find an opportunity that fits your skills.`, `Explore up to five internships matched to your saved CV.` and the longer recommendation introduction. Functional headings, estimate labeling, empty states and useful validation/help remain.
- Faculty home: removed introductory administration copy and descriptive dashboard cards. Replaced them with links to students, companies, advertisements, practice tracking and RSS.
- Company home: removed the welcome/role introduction and decorative portal label above the title. Account identification and links to advertisements, diaries and password changes remain.
- Replaced large green display typography, colored accent headings, decorative marks, green badges, rounded card styling, shadows and excessive whitespace with Arial, black text, white/light-gray surfaces, blue links, plain borders, compact spacing and small headings. Required recommendation cards remain as simple bordered blocks.

## Translated interface

- Navigation, browser titles, headings, buttons, links, table headings, labels, placeholders, accessibility labels and image descriptions across all three portals.
- Login/logout, loading, empty results, success notices, validation, expired sessions, authorization failures, conflicting edits, failed imports and service/provider errors.
- Displayed application statuses: `Na čekanju`, `Prihvaćena`, `Odbijena`; displayed advertisement statuses: `Nacrt`, `Objavljeno`, `Zatvoreno`, `Arhivirano`. Database/API enum values stay unchanged.
- CV sections and education/experience types, photo controls, saved preview and PDF download. A Serbian photo-selection button replaces the native file input caption in the student portal.
- PDF section/page labels and displayed dates. The existing Europass-style structure, embedded fonts, user content and authorized download flow remain intact.
- Serbian Latin month names in Angular, numeric display dates in JSP/PDF, Serbian JSP native validation messages and safe Serbian HTTP error pages. Submitted date values retain their ISO format.
- RSS title, description, field labels and language metadata.
- AI instructions now request short Serbian Latin Ijekavian explanations. Prompt version 3 invalidates cached results generated with the prior English-language prompt. Scores and explanations still come from the configured model and remain estimates. The user explicitly accepts Ekavian wording in model-generated explanations; application-controlled text remains Ijekavian.

## Demonstration data and preservation

Development-only migration V8 translates unchanged seeded advertisement titles/descriptions/requirements, company descriptions, CV summary/education/interests, diary examples and company/faculty feedback. Record revisions are incremented where needed. Existing user edits and independently created advertisements are preserved. Proper names, account names, email addresses and technology names retain their original spelling. User-entered free text is displayed as entered rather than automatically translated.

The original migrations remain unchanged. Fresh development startup applies V1–V8; schema-only non-development startup applies V1/V3–V6 without demonstration content. The migration check verifies localized seed content, edit preservation and repeat-run stability.

## Verification

Build, live workflow, migration and browser results are recorded in [the milestone plan](plan.md). Existing browser checks follow Serbian controls and retain the original authorization, validation, stale-edit, CSV, photo/PDF, application, diary and provider-failure assertions. Narrow-screen checks also verify the plain login layout, Serbian document language and absence of welcome slogans.


## Remaining wordmark removal

The subsequent demo-data follow-up removes the remaining visible `InternHub` header wordmarks from all three portals, login/error pages and the student copyright footer. Plain portal labels and navigation remain; document titles retain the application name.


## Moderate readability refinement

A subsequent approved refinement gives all three portals a muted blue-gray palette, clearer table headers/rows, better field/button spacing and modest rounded surfaces. Home links use compact utility tiles and student navigation indicates the active route. Headings stay small; no welcome copy, logos or promotional sections return. The result is deliberately more finished than the bare grayscale layout while retaining the simple Serbian interface.
