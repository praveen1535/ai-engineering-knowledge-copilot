# AI Engineering Knowledge Copilot

Upload engineering PDFs → ask questions → get grounded answers with citations.

**Stack:** Next.js + TypeScript frontend · Spring Boot (Java 17) backend · PostgreSQL (H2 file fallback) · PDFBox · Docker · GitHub Actions CI · Render free tier.

## Features
- **Copilot tab:** chat over indexed docs; answer + citations (document, page, chunk, score, snippet), mode + latency + estimated tokens.
- **Documents tab:** PDF upload/list/status/delete. Pipeline: upload → PDFBox text extraction per page → chunking (~900 chars, 150 overlap) → local embeddings → vector storage/search.
- **Evaluation tab:** fixed question set over seeded docs; retrieval hit, precision proxy, citation coverage, latency, failure cases (incl. a negative question).
- **Telemetry tab:** latency, estimated token usage, retrieved-chunk counts, errors.
- **Settings tab:** LLM provider/model status (never secrets), embedding model, retrieval settings.
- **Seeded demo docs:** Spring Boot API design, PostgreSQL indexing, Redis caching, JWT/Spring Security, Docker/GitHub Actions, WebSockets — demo works immediately, no key needed.

## How answers work (honest design)
1. Question is embedded and matched against chunk vectors (cosine similarity + keyword overlap) in Java. Vectors are stored in the database (PostgreSQL-compatible schema; pgvector can replace the Java cosine step later).
2. **Embeddings are local and deterministic** (hashed unigram/bigram TF, 256-dim, normalized) — free, no API key, explainable. Quality is below hosted embedding models; the `EmbeddingService` is the single swap point.
3. **LLM is optional/provider-agnostic:** set `LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL` (OpenAI-compatible `/chat/completions`) and answers are generated from retrieved context with citations. If unset or the provider is down, a **grounded extractive fallback** composes the answer from the most relevant sentences of retrieved chunks — so the deployed demo always works free.
4. Reliability: empty/scanned PDFs, non-PDF uploads, chunking failures and LLM downtime produce clear status/errors instead of silent failures.

## Run locally
Backend:
```bash
cd backend && mvn spring-boot:run   # http://localhost:8080/api/health
```
Frontend:
```bash
cd frontend && npm install && npm run dev   # http://localhost:3000 (proxies /api to :8080)
```
Docker Compose (frontend + backend in one image, PostgreSQL):
```bash
docker compose up --build   # http://localhost:3000
```

## Environment variables
| Var | Purpose |
|---|---|
| `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | PostgreSQL JDBC (omit → H2 file fallback) |
| `LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL` | Optional OpenAI-compatible LLM |
| `RETRIEVAL_TOP_K` | Chunks retrieved per question (default 5) |
| `PORT` | Public frontend port (Render sets this) |

## Deployment (Render free)
One Docker web service: Next.js serves the public port and proxies `/api` to Spring Boot on internal 8080. `render.yaml` is included. Free-tier caveats: cold starts after inactivity; H2 file data is ephemeral across redeploys (seeded docs re-create automatically; uploaded docs may reset). Attach Render PostgreSQL and set the datasource env vars for persistence.

## Demo flow
1. Open the app → Copilot tab → ask “How does Redis cache-aside reduce API latency?” → grounded answer with citations.
2. Documents tab → upload any text-based engineering PDF → status READY with page/chunk counts → ask about it.
3. Evaluation tab → Run evaluation. Telemetry tab → see latency/tokens. Settings → confirm local grounded mode.

## Interview talking points
- RAG pipeline end-to-end: extraction, chunking trade-offs, embeddings, cosine retrieval, prompt assembly, citations.
- Why local embeddings + extractive fallback: zero-cost demo, no key dependency, graceful degradation when the LLM is down.
- Evaluation: retrieval hit/precision proxy, citation coverage, negative-case testing.
- Telemetry: latency/token/error logging per operation.
- Next steps: pgvector, hosted embeddings, OCR for scanned PDFs, auth, streaming answers.

## Limitations
No auth (public demo — do not upload sensitive PDFs), no OCR, local embedding quality, estimated token counts in local mode, ephemeral storage on free tier without PostgreSQL.
