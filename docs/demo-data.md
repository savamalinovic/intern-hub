# Expanded demonstration scenario

The development scenario contains four active companies, six internships per company and twelve students with structured CVs and photographs. Application counts include pending, accepted and rejected records and range from zero to three per internship. Existing applications, diaries, evaluations, edited CVs and independently created advertisements are retained.

## Accounts

All demonstration accounts use `InternHub123!`. The password is synthetic and intended only for the local demonstration setup.

| Company | Username | Internship count |
| --- | --- | --- |
| Northstar Software | `company.demo` | 6 |
| River Labs | `company.river` | 6 |
| Atlas Systems | `company.atlas` | 6 |
| Orion Digital | `company.orion` | 6 |

The previous inactive River Labs account is renamed to `company.river` and activated while retaining its identifiers and company profile. Authentication verification creates an isolated inactive account for its negative scenario rather than depending on an inactive demonstration company.

The existing `faculty.demo` and `student.demo` accounts remain available. Other student usernames and their names are listed in `backend/src/main/resources/demo/scenario.json`. The scenario includes six women and six men, with fictional `.example.test` email addresses.

## CSV files

- [students-import.csv](examples/students-import.csv): three additional students that are not preloaded. Use this file for an actual faculty CSV-upload demonstration. These accounts start without internship applications, so importing them does not change the seeded per-internship counts.
- [students.csv](examples/students.csv): eleven new preloaded demonstration students, in the same import format. Together with the existing Ana account they make twelve. This file is a reference/export of already seeded accounts; reimporting it into the expanded database correctly reports duplicates instead of creating more accounts.

Both files use UTF-8, the six required header fields and synthetic passwords. Faculty uploads create accounts and registry records; students subsequently save their own CVs and upload photographs through the student portal.

## Photographs and CVs

The six female demonstration profiles use a gray avatar and the six male demonstration profiles use a blue avatar. Both abstract avatars are generated JPEGs bundled under `backend/src/main/resources/demo/photos/`. Existing user photographs are preserved. CVs include education, skills, interests and example experience; application-linked company viewers and PDF downloads use the same saved CV/photo.

## Initialization and verification

Development-only Java migration `db.devdata.V9__expand_demo_scenario` reads the bundled manifest and photograph assets during backend startup. It fills the scenario without deleting application history. Non-development schema-only startup does not execute this migration or load demo data. Existing versioned SQL migrations remain unchanged.

The per-internship counts describe the prepared demonstration dataset, not a new product restriction: real students may still submit applications normally. User-created records are not silently deleted to enforce a presentation count. Newly seeded internship dates are relative to initialization; persistent demonstration data can eventually expire and should then be edited through the company portal.

`python3 scripts/verify-demo-scenario.py` verifies the prepared dataset, all twelve private CV/photo endpoints, company CV/photo/PDF access and the separate CSV import. It temporarily imports and removes only the three import-example accounts; run it before importing that file yourself. `verify-release.py` includes this check.

Live and empty-schema verification results are recorded in [the milestone plan](plan.md).

The verified working dataset contains 37 applications: 13 pending, 12 accepted and 12 rejected. Five advertisements have no applicants, seven have one, six have two and six have three. Fresh initialization may distribute individual records differently because existing user history and advertisements are preserved.
