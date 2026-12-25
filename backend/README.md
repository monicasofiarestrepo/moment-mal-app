# Flashpause API

NestJS + TypeScript backend for the Flashpause flashcard marketplace.

## Requirements

- Node.js 24 (`node -v`)
- pnpm (`pnpm -v`) — always pnpm, never npm/yarn
- Docker Desktop (from Sprint 0 step "Postgres" onwards)

## Run locally

```bash
cd backend
pnpm install          # installs exactly what pnpm-lock.yaml says
pnpm start:dev        # starts on http://localhost:3000 and restarts on file save
```

In another terminal:

```bash
curl localhost:3000/          # Hello World!
curl localhost:3000/health    # {"ok":true}
```

Stop the server with `Ctrl+C`.

To use another port: `PORT=4000 pnpm start:dev`.

## Tests

```bash
pnpm test             # unit tests (src/**/*.spec.ts)
pnpm test:watch       # unit tests, re-run on save
pnpm test:e2e         # end-to-end tests (test/**/*.e2e-spec.ts), real HTTP via supertest
pnpm test:cov         # unit tests + coverage report in coverage/
```

## Other scripts

```bash
pnpm lint             # oxlint
pnpm format           # prettier
pnpm build            # compile to dist/
pnpm start:prod       # run the compiled build (node dist/main)
```

## Endpoints

| Method | Path      | Response           | Purpose                           |
|--------|-----------|--------------------|-----------------------------------|
| GET    | `/`       | `Hello World!`     | Scaffold placeholder              |
| GET    | `/health` | `{ "ok": true }`   | Liveness check (Kubernetes probe) |
