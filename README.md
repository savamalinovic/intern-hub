# InternHub

InternHub manages internships from the first search to the final evaluation. Students browse listings, build and export a CV, apply, track every application status and keep weekly practice diaries. Companies manage ads, review applicants and evaluate placements. Faculty staff manage accounts, import students by CSV and evaluate placements independently.

An Angular student portal and two Servlet/JSP portals for faculty and companies share a Spring Boot REST backend. The backend owns authorization, business rules and access to the single PostgreSQL database.

## AI Recommendations

Students open **Preporuke** to see up to five internships ranked for their saved CV, with a match estimate and a short explanation on each card.

1. The backend extracts the CV summary, education and training, experience, skills and interests. It omits explicit identity, contact and photo fields. Free text is included as entered. [CV extraction](backend/src/main/java/com/internhub/recommendations/RecommendationCvText.java)
2. It sends that text and the full catalog in bounded batches to the configured provider (Groq, Gemini or local Ollama). Each batch includes titles, descriptions, requirements, technologies and availability. The prompt requests one 0–1 score and a short Serbian Latin explanation per ad. [Batching and response schema](backend/src/main/java/com/internhub/recommendations/ai/AiProtocol.java)
3. The backend validates that every expected ID appears exactly once with an in-range score and a nonblank explanation of up to 600 characters. It saves the complete result, then returns up to five currently available ads sorted by descending score. Search and pagination work on that ranked list. [Ranking service](backend/src/main/java/com/internhub/recommendations/RecommendationService.java)

A saved run is reused while the CV revision, catalog fingerprint (including availability), provider, model and prompt version still match. The portal requests a fresh run when it opens with missing or stale results. If the inputs change during inference, the backend discards the run before saving. Invalid or incomplete batches, timeouts and quota failures leave prior runs intact and show a retryable error. Students can still browse and apply through the regular catalog. [Snapshot and persistence](backend/src/main/java/com/internhub/recommendations/RecommendationSnapshots.java) · [Provider tests](backend/src/test/java/com/internhub/recommendations/ai/ProviderAiScorerTest.java) · [PostgreSQL integration check](scripts/verify-recommendations.py) · [Browser check](scripts/verify-recommendations-browser.mjs)

### Try the recommendation demo

Use Java 21, Maven 3.9+, Node.js 24.15+ in major version 24 with npm, Python 3 and Docker Compose. From the repository root, build the backend JAR and install the Angular dependencies.

```bash
mvn -pl backend -am package -DskipTests
npm --prefix student-web ci
docker compose up -d --wait database
```

Run each command below in its own terminal. Port 8080 must be free for the fixture backend.

```bash
python3 scripts/recommendation_test_support.py --backend-port 8080 --demo
```

```bash
./scripts/run-student.sh
```

Once both terminals report readiness, open [the student portal](http://localhost:4200), sign in as `student.milica` with `InternHub123!` and select **Preporuke**. The synthetic CV lists Angular, TypeScript and CSS. Expect five recommendations across two pages, led by **Praksa za razvoj Angular interfejsa** at **96%**. Reload to see the same saved ranking. The local fixture supplies scripted scores and explanations with no API key or external provider. Seeded ads are dated at first startup. If they expire in an existing database, update their dates through the company portal. [Demo data](docs/demo-data.md)

![Student recommendations showing the top three scripted matches](docs/images/recommendations-demo.png)

### What was verified

- **Live Groq.** On 2026-11-24, `openai/gpt-oss-20b` returned a complete set of scores and explanations for three demo ads. The backend saved them and reused the run. On 2026-11-27, prompt version 3 returned complete results for four ads, the portal displayed Serbian Latin explanations and reload reused the saved result. [Verification log](docs/plan.md#recommendation-verification--2026-11-2324)
- **Local tests.** The HTTP fixture and real PostgreSQL exercise full-catalog batching, request-field minimization, ranking, cache invalidation, and all-or-nothing persistence on quota, timeout and invalid responses. Chromium covers cards, search, pagination, cache reuse and recovery. Gemini and Ollama have local protocol coverage. [Fixture commands](docs/local-demonstration.md#recommendation-fixture-verification)
- **Ranking quality.** On 2026-12-04, the same Groq model scored all 24 ads for each of six synthetic CVs. Five predefined pairwise comparisons ranked as expected and one tied. The evaluation records issues including a requirement the model invented. [Scenarios and results](docs/recommendation-evaluation.md)

## Run all three portals

See the [local setup and role walkthrough](docs/local-demonstration.md) for the full build, portal URLs, demo logins and verification commands. AI is disabled by default. Optional keys belong in the ignored `config/backend.local.properties`. [Provider setup](docs/local-demonstration.md#ai-provider-setup)

[Architecture and data model](docs/architecture.md) · [Demo data](docs/demo-data.md) · [Requirements coverage](docs/requirements-coverage.md) · [Milestone plan](docs/plan.md)
