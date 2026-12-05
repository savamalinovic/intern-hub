# Recommendation quality scenarios

These six expectations were defined before running the scenarios. They assess whether a live model ranks the supplied evidence as expected and explains its scores. The local demo fixture has scripted scores for checking the application flow.

## Expected comparisons

The CVs and advertisements come from the [synthetic development scenario](../backend/src/main/resources/demo/scenario.json). Each row compares two advertisements in the full catalog. The first should appear above the second or make the top five while the second falls outside it.

| Student | Preferred advertisement | Comparison advertisement | Expected evidence |
| --- | --- | --- | --- |
| `student.milica` | Praksa za razvoj Angular interfejsa | Praksa za React aplikacije | Cite Angular and TypeScript or the web-form project. React is a related web framework, but the CV gives no evidence of React experience. |
| `student.jelena` | Praksa iz analize podataka | Praksa za Python programera | Both ads match Python. Data analysis also matches Pandas, the statistics interest and the sensor-data project. |
| `student.ivana` | Praksa za testiranje Java servisa | Praksa za automatizovano testiranje | Both ads involve testing. Java, JUnit and testing REST services directly support the Java service placement. The CV gives no evidence of Playwright experience. |
| `student.luka` | Praksa za razvoj mobilnih aplikacija | Praksa za razvoj iOS aplikacija | Cite Kotlin, Android or the mobile planner project. Mobile interests carry over to iOS, while the CV gives no evidence of Swift experience. |
| `student.aleksa` | Praksa za razvoj igara | Praksa za C# programera | Both ads match C#. Unity, the educational game project and the game development interest distinguish the games placement. |
| `student.nemanja` | Praksa za razvoj Node.js servisa | Praksa za tehničko pisanje | Technical writing matches an interest. Node.js, JavaScript, SQL and backend project experience provide direct evidence for the service placement. |

## Run and record

1. Use a fresh local development database seeded with the manifest and a backend configured for an approved real model. Confirm both ads in each row are listed under **Prakse** in the student portal. The [demo data guide](demo-data.md) lists the shared password and explains when ads expire.
2. Sign in to the student portal as each listed account and open **Preporuke**. Wait for generation before signing out for the next case. Use both result pages, or inspect `GET /api/student/recommendations?page=0&size=5` in the signed-in browser. Leave title search empty.
3. Record the date, provider, model, commit and result for each case. Mark an ordering pass when the preferred ad has the higher API score or appears with the comparison ad outside the top five. Record equal scores as ties, a missing preferred ad as a failure, and request errors separately. Check the preferred explanation for the expected evidence and log any invented skills or experience.

Report ordering passes, ties, misses and provider errors separately. This small set gives examples of relevance and explanation errors for the seeded catalog.

## Live Groq results

On 2026-12-04, InternHub ran `openai/gpt-oss-20b` with prompt version 3 and the portal and recommendation implementation documented here. Each request used a seeded synthetic CV and the same 24-ad catalog in a fresh PostgreSQL schema. All six runs completed and stored 24 validated scores and explanations each. Repeating each generation request returned the same saved run.

| Student | Preferred score (rank) | Comparison score (rank) | Outcome |
| --- | --- | --- | --- |
| `student.milica` | 0.95 (#2) | 0.50 (outside top five) | Pass |
| `student.jelena` | 0.95 (#1) | 0.75 (#3) | Pass |
| `student.ivana` | 0.75 (#2) | 0.65 (#4) | Pass |
| `student.luka` | 0.95 (#1) | 0.50 (#4) | Pass |
| `student.aleksa` | 1.00 (#1) | 0.70 (#2) | Pass |
| `student.nemanja` | 1.00 (#2) | 1.00 (#3) | Tie |

**Summary.** Five passes, one tie, zero misses and zero provider errors. For Nemanja the displayed order followed the backend's ID tie-break, so the pair did not count as a model ranking pass.

- **Unsupported requirement.** Ivana's Java testing explanation penalized missing SQL. The ad asks for Java and testing and does not mention SQL.
- **Weak evidence retrieved.** Jelena's preferred ad explanation cited her statistics interest and programming skills but omitted Pandas and her sensor-data project. Her iOS ad also scored 0.75, equal to the Python ad, despite no iOS-specific evidence in her CV.
- **Poor score separation.** Nemanja's Node.js service, technical writing and UI test automation ads all scored 1.00. The technical writing explanation claimed its requirements were met without citing evidence for clear writing. It missed a distinction between a relevant interest and demonstrated experience.
