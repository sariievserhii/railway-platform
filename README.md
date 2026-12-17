# Railway Platform: Spring Boot microservices

A railway-management system: stations, lines, a dispatcher console for trains and trips, and event-driven notifications.

**Stack:** Java 25 · Spring Boot 4.2 · Spring Cloud 2026.0 (Gateway, Eureka, LoadBalancer, Resilience4j) ·
Spring Security (OAuth2 resource server) · Keycloak 26 · nginx · Redis · PostgreSQL 18 + Liquibase ·
Apache Kafka 4.3 (KRaft) · OpenTelemetry → Elastic APM → Elasticsearch 9.5 + Kibana · Testcontainers · k6 · Trivy ·
Docker Compose

## Architecture

```
 browser / client
   │ https://localhost (TLS 1.2/1.3, HSTS)            only public port: 443 (80 redirects)
   ▼
 ┌──────────────────────────────┐  per-IP rate + connection limits, timeouts, 64 KB body cap,
 │ edge (nginx)                 │  Keycloak admin paths blocked
 └──────┬──────────────┬────────┘
   /auth/│TLS           │TLS  everything else
        ▼              ▼
 ┌────────────┐   ┌──────────────────────────────┐
 │ keycloak   │   │ api-gateway :8443            │  verifies Keycloak JWTs (JWKS, issuer, audience),
 │ login, MFA,│   │ (Spring Cloud Gateway)       │  per-user limits in Redis (TLS), audit log,
 │ tokens     │   └──────────────┬───────────────┘  lb://<service>, retry (GET), circuit breaker + /fallback
 └────────────┘                  │
                                        │ service discovery           ┌────────────────────────┐
                                        ├────────────────────────────▶│ discovery-server :8761 │ Eureka
        ┌──────────────────┬────────────┴─────────┬─────────────────┐ └────────────────────────┘
        ▼                  ▼                      ▼                 ▼
 station-service x2   line-service          dispatch-service    notification-service
   (station_db)        (line_db)              (dispatch_db)       (notification_db)
        ▲                  │ ▲                    │  ▲                ▲
        └─── RestClient ───┘ └──── RestClient ────┘  │                │
     (@LoadBalanced + CircuitBreaker + JWT propagation + tracing)     │
                           └──▶ Kafka railway.line-events ──────────▶ ┤ (dispatch auto-cancels trips)
                                Kafka railway.trip-events ◀───────────┘

 every service ──OTLP (traces, logs, metrics)──▶ apm-server :8200 ──▶ elasticsearch :9200 ◀── kibana :5601

 TLS on every hop to infrastructure (Keycloak, Postgres, Kafka, Redis, Elasticsearch, APM, Kibana);
 gateway → service and service → service HTTP stays inside the private Docker network (still carries the JWT).
```

| Module | Responsibility |
|---|---|
| `common` | Shared Kafka event contracts (`TripEvent`, `LineStatusEvent`, `Topics`) |
| `security-common` | Keycloak JWT validation (`JwtSupport`: signature, issuer, audience), role mapping, resource-server filter chain, security audit filter, bearer-token propagation |
| `observability-common` | OpenTelemetry Logback appender wiring + shared `logback-spring.xml` (logs exported via OTLP with trace ids) |
| `discovery-server` | Eureka registry |
| `api-gateway` | JWT check, per-user rate/concurrency limits (Redis), audit log, `lb://` routing, GET retry, per-route circuit breaker with logged fallback |
| `station-service` | Stations; 2 replicas (`X-Served-By` shows load balancing); ETag / If-Match optimistic concurrency |
| `line-service` | Lines + ordered stops + status; validates stops against station-service; publishes `LineStatusEvent` |
| `dispatch-service` | Trains & trips (schedule → depart → position/delay → arrive / cancel); pessimistic + optimistic locking; publishes `TripEvent`; cancels scheduled trips when a line closes |
| `notification-service` | Consumes both topics, idempotent notification log (`INFO/WARNING/CRITICAL`) |

## Run

```bash
sh scripts/init-env.sh            # once: random secrets -> .env (git-ignored; only adds missing ones)
sh scripts/init-certs.sh          # once: private CA + TLS certificates -> certs/ (git-ignored)
./mvnw clean verify               # unit + Testcontainers integration tests (needs Docker)
docker compose up -d --build      # everything incl. edge, Keycloak, Postgres, Kafka, Redis, Elasticsearch, APM
sh load-test/wait-ready.sh        # waits until all routes answer through the edge
sh scripts/security-check.sh      # replays 87 attacks against the running stack
sh scripts/scan-vulnerabilities.sh  # Trivy: known CVEs in every image and in our jars, secrets in the repo
```

GitHub Actions (`.github/workflows`): **CI** builds and runs all tests (including Testcontainers) and lints the
scripts, compose file and workflows on every pull request and push to `master`. **Security scan** runs Trivy on the
service images and the repository on pull requests, pushes and every Monday. Actions are pinned to commit SHAs and
updated by Dependabot.

Trust `certs/ca.crt` in your browser/OS (or pass `--cacert certs/ca.crt` to curl) to use the HTTPS URLs without warnings.
Keycloak and Postgres need fresh volumes when switching from an older version of this stack: `docker compose down -v`.
PostgreSQL 18 keeps its data in a new volume, `pgdata18`; the old PostgreSQL 17 volume (`<project>_pgdata`) is no longer
used and can be removed with `docker volume rm` once nothing in it is needed (or migrated with `pg_upgrade`/`pg_dump`).

| URL | What |
|---|---|
| https://localhost | **web console** (sign in with a human user from `.env`, TOTP set up at first login); the API at `/api`, Keycloak at `/auth` |
| https://localhost/swagger-ui.html | **Swagger UI**: every service's API, "Authorize" signs in through Keycloak |
| https://localhost:8443/auth/admin | Keycloak admin console, this machine only (`kcadmin` / `KEYCLOAK_ADMIN_PASSWORD`) |
| http://localhost:8761 | Eureka dashboard (`eureka` / `EUREKA_PASSWORD`) |
| https://localhost:5601/app/apm/services | **Kibana → APM** (`docker compose --profile ui up -d kibana`; `elastic` / `ELASTIC_PASSWORD`) |
| http://localhost:8090 | Kafka UI (`docker compose --profile tools up -d kafka-ui`) |

Needs ~6 GB of Docker memory (Elasticsearch 768 MB heap, each JVM incl. Keycloak capped at 768 MB; Kibana +1 GB).

### Platform support (Windows, macOS, Linux; Intel/AMD and ARM)

The application runs in containers and every image exists for `amd64` and `arm64` (Apple Silicon, ARM servers).
The Java code has no OS-specific paths, line endings or locale-dependent logic. The scripts are POSIX `sh`, checked
with `dash` and BusyBox `ash`; files used inside containers are forced to LF line endings by `.gitattributes`.

| You need | Notes |
|---|---|
| Docker (Desktop or Engine) with Compose v2 | everything else runs in containers |
| JDK 25 | only to build and run tests (`./mvnw` / `mvnw.cmd`) |
| `sh`, `curl` ≥ 7.66, `openssl` 3.x | for the scripts. **Windows:** Git Bash. **macOS:** `openssl` is LibreSSL, so `brew install openssl@3` and put it first in `PATH` (`security-check.sh` tells you). `init-certs.sh` needs no JDK: without `keytool` it uses the one in the Temurin image. |

| OS | Extra step |
|---|---|
| Linux | Elasticsearch needs `sudo sysctl -w vm.max_map_count=262144` (Docker Desktop already sets it). With SELinux (Fedora, RHEL) add `:z` to the bind mounts in `compose.yaml`. Rootless Docker can't bind ports 80/443: use rootful Docker or allow it with `sysctl net.ipv4.ip_unprivileged_port_start=80`. |
| macOS | nothing beyond OpenSSL 3 for the scripts |
| Windows | run scripts from Git Bash. In `docker run -v "$PWD/..."` commands, use `"$(pwd -W)/..."` and `MSYS_NO_PATHCONV=1` (the scripts already do this) |

### Patched infrastructure images

`docker/images/{kafka,postgres,nginx}` extend the official images with security fixes the upstream images don't
ship yet: Alpine package upgrades, Postgres' outdated `gosu` replaced by `su-exec`, and Kafka's bundled
`lz4-java`/`snappy-java` replaced by fixed releases (SHA-256 pinned in the Dockerfile). Each Dockerfile says when it
can be dropped; Dependabot proposes newer base tags.

## Security

Defence in depth: the edge limits abuse per IP, Keycloak authenticates, the gateway verifies the token and limits
per user, and every service verifies the token again and enforces roles itself.

| Layer | Protection |
|---|---|
| Edge (nginx) | the only public port (443; 80 redirects). TLS 1.2/1.3, HSTS and security headers, no version banner. Per IP: 100 req/s (burst 200) for the API, 5 req/s (burst 20) for `/auth`, 50 concurrent connections. Header/body timeouts against slowloris, 64 KB body cap. Keycloak's admin console/API and master realm return 403. Sets `X-Forwarded-For` itself, so clients can't spoof their IP. |
| Identity (Keycloak, realm `railway`) | humans log in on Keycloak's page only (authorization code + PKCE, **password grant disabled**). **TOTP second factor** required. Password policy: ≥ 12 chars, not the username, no reuse of the last 3. **Brute-force lockout** after 5 failures (growing wait, up to 15 min). Login and admin events recorded. Access tokens live 5 min; refresh tokens rotate. |
| Machine clients | confidential clients `railway-<role>-bot`, client-credentials grant, secrets in `.env` |
| Gateway | verifies RS256 signature (realm JWKS), issuer, audience `railway-api`, expiry. Per user: 200 req/s and 50 in-flight requests, counted in **Redis** so every gateway replica shares one budget (fails open if Redis is down; the edge limits still apply). |
| Services | verify the token again and enforce roles; service-to-service calls forward the caller's JWT |
| Transport | TLS with certificates from a private CA on every infrastructure hop; Postgres (`hostnossl … reject`), Kafka (`SASL_SSL` only), Redis (TLS port only) and Elasticsearch refuse plaintext. Clients verify certificates and host names (`sslmode=verify-full`, JVM truststore with only the internal CA). |
| Data stores | one least-privilege login per service and database, Kafka ACLs per topic, Elasticsearch writer that can only append |
| Audit | structured `AUDIT` events (`audit.event`, user, method, path, status, client IP), exported with the logs to Elasticsearch: `authentication-failed`, `access-denied`, `rate-limited` (gateway), `change` with the user who made it (services). Keycloak keeps its own login/admin events. |
| Supply chain | `scripts/scan-vulnerabilities.sh` (Trivy, no account needed): fixable HIGH/CRITICAL CVEs in every image, including the libraries in our jars, plus secrets in the repository. Exit code 1 on findings, for CI. `.github/dependabot.yml` opens weekly update PRs for Maven, Dockerfiles, compose images and GitHub Actions once the repository is on GitHub. The Testcontainers image tags in `test-support` (`PostgresContainers`, `KafkaContainers`) aren't seen by Dependabot: keep them in step with `compose.yaml`. |

| Realm role | Can |
|---|---|
| `VIEWER` | read everything |
| `OPERATOR` | + create/update stations and lines, open/close lines |
| `DISPATCHER` | + register trains, schedule and drive trips |
| `ADMIN` | everything + `/actuator/**` (user `admin` and `railway-admin-bot` also hold OPERATOR and DISPATCHER) |

```bash
set -a; . ./.env; set +a
TOKEN=$(curl -s --cacert certs/ca.crt https://localhost/auth/realms/railway/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=railway-dispatcher-bot -d "client_secret=$DISPATCHER_CLIENT_SECRET" \
  | jq -r .access_token)
curl --cacert certs/ca.crt -H "Authorization: Bearer $TOKEN" https://localhost/api/trips
```

Human users `admin`, `operator`, `dispatcher`, `viewer` (passwords in `.env`) set up TOTP at their first login.

* The Resilience4j circuit breaker runs on the caller thread (`disable-thread-pool: true`), so the security and
  tracing contexts are not lost on service-to-service calls.
* Tests don't need Keycloak: `TestJwt` (security-common test-jar) signs tokens with a test key, and `@TestBean`
  swaps the JWKS-based decoder for one that trusts that key. Issuer and audience rules are tested the same way.

## Web console

`web-console/`: React 19 + TypeScript (Vite), built into the nginx edge image and served at `https://localhost/`.

| Section | Everyone | Operator / admin | Dispatcher / admin |
|---|---|---|---|
| Network | map of all lines and stations (drawn from station coordinates), line list | open / maintenance / close a line | |
| Stations | list with filter | activate / deactivate | |
| Trips | list with status and line filters, updates every 15 s | | register trains, schedule trips; depart, report position, delay, arrive, cancel (only what the trip's state allows) |
| Notifications | latest 50, by severity, updates every 10 s | | |

* **Login:** Keycloak's `railway-web` client, authorization code + PKCE (`oidc-client-ts`). Passwords and the TOTP
  second factor are entered on Keycloak's page, never in the app. Access tokens (5 min) are renewed with the refresh
  token and kept in the tab's session storage. After login you return to the section you started from.
* **Same origin:** the console, `/api` and `/auth` are all served from `https://localhost`, so there's no CORS.
* **Roles** come from the token's `roles` claim and only hide actions. The services enforce every rule themselves.
* **Errors:** the services' RFC 9457 problem details are shown as they are ("Train IC-1 is already assigned…").
* **Content-Security-Policy:** scripts, styles and requests from this origin only. No inline code, no `eval`, no
  third-party hosts (no map tiles either), and the console can't be framed. The API keeps `default-src 'none'`.

```bash
cd web-console
npm ci
npm run typecheck && npm test && npm run build   # what CI and the edge image build run
```

The edge image runs the type check and tests during `docker compose build`, so a broken console is never deployed.
`npm run dev` starts Vite's dev server, but Keycloak only accepts `https://localhost/` as a redirect address: develop
against the built console, or add `http://localhost:5173/*` to the `railway-web` client in Keycloak's admin console.

## API documentation: Swagger UI

**https://localhost/swagger-ui.html** shows the OpenAPI description of every service (pick one under "Select a
definition"). **Authorize** signs in through Keycloak (the console's client, authorization code + PKCE, MFA on
Keycloak's page); **Try it out** then calls the real API through the edge and the gateway with your token and roles.

* Each service generates its description from its controllers (`springdoc-openapi`, shared configuration in
  `service-support`: title, Keycloak login, server `/`). The gateway routes `/v3/api-docs/<service>` to it and
  serves the Swagger UI.
* The descriptions are public: they list endpoints and shapes, no data. Every call still needs a token. To hide them
  in production, set `springdoc.api-docs.enabled=false` in the services and drop the Swagger routes.
* The Swagger pages get their own CSP: inline *styles* (Swagger UI needs them), but scripts still from this origin only.

The edge reads `docker/nginx/*.conf` from bind mounts: after changing only those files, apply them with
`docker compose exec edge nginx -s reload` (an unchanged image doesn't recreate the container).

## Code quality: SonarQube

A local **SonarQube Community Build** (compose profile `quality`, http://localhost:9000) analyses two projects:
`railway-platform` (the Java modules, with the coverage of unit **and** integration tests from JaCoCo) and
`railway-web-console` (TypeScript, with Vitest coverage).

```bash
sh scripts/sonar-scan.sh                          # all tests with coverage, then both analyses (~10 min)
SKIP_TESTS=1 sh scripts/sonar-scan.sh             # reuse the last coverage, analyses only (~3 min)
MAKE_ROOM=1 sh scripts/sonar-scan.sh              # not enough Docker memory: pause Elasticsearch/APM meanwhile
```

The script creates SonarQube's database in the stack's TLS-only Postgres, replaces the default `admin/admin` with
`SONAR_ADMIN_PASSWORD` from `.env`, uses a token that's revoked at the end, and prints each project's quality gate
and measures.

* **Memory:** SonarQube needs ~2 GB and the scanner ~1.5 GB. The script checks free Docker memory before starting
  either (running them without it first breaks Docker's DNS, then hangs the whole engine) and runs the tests
  *before* SonarQube starts, because Testcontainers and SonarQube don't fit together next to the stack.
* **Result:** both quality gates pass with **0 open issues**. Two CSRF findings were reviewed and are documented in
  the code (stateless bearer-token APIs; Eureka accepts only JSON/XML, which was tested); the others were fixed.
* **Coverage:** Java 61%, web console 46% (pages are tested through the browser checks, not unit tests yet).

`./mvnw verify` writes `target/site/jacoco/` in every module; `cd web-console && npm run coverage` writes `coverage/`.

## Database: Liquibase

Each service owns its database and schema (`src/main/resources/db/changelog`, SQL changesets). Hibernate only
**validates** (`ddl-auto: validate`). Demo seed data uses Liquibase context `demo` (default), so tests run with
context `test` and start empty. Highlights: unique constraints, check constraints on enums, indexes for every query path,
`version` columns for optimistic locking, and a **partial unique index** `ux_trips_one_active_per_train`.

Demo network (83 stations, 15 lines; distances and coordinates are realistic approximations):

| Region | Lines |
|---|---|
| Ukraine | L1 Kyiv – Lviv, L2 Kyiv – Odesa, L3 Kyiv – Kharkiv |
| Former Yugoslavia | L4 Ljubljana – Zagreb – Belgrade, L5 Zagreb – Split (Lika railway, diesel), L6 Belgrade – Niš – Skopje, L7 Belgrade – Bar, L8 Sarajevo – Mostar – Ploče, L12 Sarajevo – Doboj – Banja Luka – Novi Grad, L13 Doboj – Tuzla – Zvornik – Ruma (diesel, into Serbia), L14 Novi Grad – Bihać – Martin Brod (Una railway, all 21 stations), **L15 Martin Brod – Knin (Una railway, CLOSED since 2010: no trips can be scheduled; its 11 stations are inactive)** |
| Greece | L9 Skopje – Thessaloniki (cross-border), L10 Thessaloniki – Athens, L11 Thessaloniki – Alexandroupoli (diesel) |

Junctions shared by several lines: Kyiv, Zagreb, Belgrade, Sarajevo, Doboj, Skopje, Thessaloniki. New demo data goes into a new
changeset (`003-…`): changesets that have already run are never edited, because Liquibase verifies their checksums.

## N+1 queries

| Where | Problem | Fix | Proof |
|---|---|---|---|
| `GET /api/trips` | EAGER `train` + EAGER `route` → 1 + 2N statements | LAZY + `@EntityGraph({"train","route"})` on every read query | `TripQueryCountIT`: exactly **1** SQL statement for any number of trips |
| `GET /api/lines` | EAGER `stops` → 1 + N | LAZY + `@EntityGraph("stops")` | `LineApiIT.listingLinesWithStopsIsOneQuery`: **1** statement |
| anything not covered | | `hibernate.default_batch_fetch_size: 50` safety net (`where id in (...)`) | `TripQueryCountIT.naiveQueryWithoutFetchPlanNeedsExtraRoundTrips` |

Tests count statements with Hibernate `Statistics` (`generate_statistics` is on in the test profile only).

## Concurrency: optimistic and pessimistic locking

| Scenario | Strategy | Why | Result | Test |
|---|---|---|---|---|
| Many dispatchers book **the same train** | **Pessimistic** `SELECT … FOR UPDATE` (`TrainRepository.lockByNumber`, 3 s lock timeout) | High contention is expected, and serializing gives exactly one winner plus clean errors | 1 × 201, rest 409 | `ConcurrencyIT.onlyOneOfMany…` (12 threads), k6 `contention` (20 VUs × 5 rounds) |
| Dispatcher departs a trip while the line-closure listener cancels it | **Optimistic** `@Version` on `Trip`/`Train` | Conflicts are rare, so no lock cost; the stale write is rejected | 409, or a Kafka redelivery that re-reads fresh state | `ConcurrencyIT.staleTripUpdate…` |
| Two operators edit the same station | **Optimistic**, end-to-end: `ETag` = version, `If-Match` required to match | Prevents lost updates across HTTP round trips | 412 Precondition Failed | `StationApiIT.etagAndIfMatch…` |
| Two transactions race on a station/line row | `@Version` | | `OptimisticLockingFailureException` → 409 | `StationApiIT.concurrentTransactions…` |
| Anything bypassing the app | DB partial unique index | Last line of defence | constraint violation | `ConcurrencyIT.partialUniqueIndex…` |

Remote calls (line-service, station-service) happen **before** the DB transaction opens (`TransactionTemplate`),
so a slow downstream service never holds a connection or a row lock.

## Event publishing: transactional outbox

line-service and dispatch-service never send to Kafka inside a business transaction. They write the event to an
`outbox_events` table **in the same transaction** as the change (`OutboxWriter`), and a relay publishes it
afterwards (`OutboxRelay`, service-support). A change and its event are committed together or not at all, even if
the service crashes in between.

| Concern | How |
|---|---|
| Delivery | at least once: marked published only after Kafka acknowledged it; consumers are idempotent |
| Order | by id; the relay stops at the first failure so a later event for the same key never overtakes it |
| Replicas | one relay at a time per database (Postgres advisory lock) |
| Tracing | the trace context is stored with the event, so the Kafka publish continues the original request's trace |
| Cleanup | published events are kept `railway.outbox.retention` (7 days) for troubleshooting, then deleted nightly (`railway.outbox.cleanup-cron`, 03:15) in batches of `railway.outbox.cleanup-batch-size` (5,000) rows, one short transaction each, by one replica at a time. Unpublished events are **never** deleted |
| Monitoring | `railway.outbox.pending` (backlog size) and `railway.outbox.pending.oldest.age` (seconds the oldest unpublished event has waited). **Alert on the age** (e.g. > 5 min): it separates "busy" from "stuck" (Kafka down, or one event failing and holding back the rest) |

## Tests: Testcontainers

`./mvnw verify` runs unit tests (surefire) and `*IT` integration tests (failsafe) against **real PostgreSQL 18 and
Kafka 4.3 containers** (`@ServiceConnection`), with Liquibase migrations and the real security filter chain
(tokens are signed by the test stand-in for Keycloak, `TestJwt`), and a real Redis for the gateway's limiter:

| Module | Integration tests |
|---|---|
| station-service | 401/403 rules, tampered token, ETag/If-Match (412), `@Version` conflict |
| line-service | circuit-breaker fallback (`stationsVerified=false` with station-service down), N+1, roles, Kafka `LineStatusEvent` |
| dispatch-service | pessimistic lock race (12 threads), optimistic conflict, partial unique index, N+1 query count, roles, Kafka `TripEvent` order/keys |
| notification-service | Kafka → DB → secured API, idempotent redelivery |

## Load test: k6

```bash
sh load-test/wait-ready.sh
docker run --rm --network railway_default --env-file .env -e SSL_CERT_FILE=/certs/ca.crt \
  -v "$PWD/certs/ca.crt:/certs/ca.crt:ro" -v "$PWD/load-test:/scripts" grafana/k6:1.8.3 run /scripts/railway-load.js
```

k6 runs inside the Docker network straight against the gateway over TLS (certificates verified), with Keycloak
client-credentials tokens. Through the edge, nginx's per-IP limit would (correctly) throttle a single-IP load generator.

Scenarios: `browse` (60 req/s reads), `dispatch` (10 VUs running full trip lifecycles), `contention` (20 VUs × 5 rounds
fighting over one train each). Thresholds: error rate < 1 %, p95 < 300 ms (reads) and < 600 ms (writes), exactly one
winner per contested train, and a teardown check that every contested train is booked exactly once.

Result on a laptop (Docker Desktop, all 13 containers on one machine, fresh JVMs):

| | value |
|---|---|
| throughput | ~128 req/s, 10.9 k requests, 0 errors |
| reads p95 / p99 | 32 ms / 73 ms (TLS, Keycloak tokens, Redis limiter in the path) |
| dispatcher writes p95 | 49 ms |
| contention | 5 winners / 95 × 409, every train booked exactly once |

**Lesson from the load test:** right after containers are recreated, the gateway can briefly route to a stale instance
(old IP) and its circuit breakers open. That's correct behaviour, but it fails traffic if load starts too early. Mitigations
now in place: Eureka lease expiry 15 s, LoadBalancer cache TTL 5 s, gateway `Retry` for idempotent GETs, fallbacks
that log their cause, and `wait-ready.sh` that also waits for all breakers to be `CLOSED`.

## JVM and GC

Each Java service runs in a 768 MB container (heap: 75% = 576 MB) with the **Serial GC**, chosen explicitly and
**measured**, not assumed. Below ~1.8 GB of memory the JVM picks Serial by itself anyway; the question was whether
G1 would do better. `load-test/measure.sh` runs the k6 test the same way for any JVM configuration (redeploy, warm-up,
measured run) and reads every GC pause from the GC log:

| Configuration | GC pause max (gateway / dispatch) | Request p95 / p99 | Verdict |
|---|---|---|---|
| Serial, no CPU limit | 26 / 22 ms | 29 / 60 ms | **kept** |
| G1, no CPU limit | 101 / 149 ms | 50 / 111 ms | worse: each JVM sizes G1's threads for all 20 host cores |
| G1, 2 CPUs per service | 29 / 30 ms | 25 / 62 ms | equal, but more GC CPU |
| Serial, 2 CPUs per service | 17 / 21 ms | 41 / 91 ms | GC equal; latency within run-to-run noise or CPU throttling |

GC logging stays on (`-Xlog:gc`, in each container's log), so every pause is visible. Revisit G1 (together with CPU
limits) if heaps grow past ~1–2 GB. Try a configuration:

```bash
JVM_OPTS='-XX:+UseG1GC -Xlog:gc:stdout:uptime,level,tags' JVM_CPUS=2 sh load-test/measure.sh g1-try
```

## Distributed tracing, logs and metrics: Elasticsearch + Kibana

* Micrometer Observation → OpenTelemetry SDK → **OTLP** → Elastic **APM Server** → Elasticsearch → **Kibana APM**.
* Traced: inbound HTTP (gateway and services), outbound `RestClient` calls, **Kafka produce and consume** (trace context
  carried in Kafka headers). Individual SQL statements are not traced yet; add `net.ttddyy.observation:datasource-micrometer-spring-boot`
  for JDBC spans.
* Logs are exported via OTLP with `trace.id`/`span.id` (Kibana shows a trace's logs next to it); the console log pattern
  also includes the trace id.
* JVM/HTTP/Kafka metrics are exported via OTLP (`management.otlp.metrics`).
* Example trace (one `POST /api/trips`):
  ```
  api-gateway           http post                        361 ms
  ├─ dispatch-service   http post /api/trips             350 ms
  │  ├─ http get  ──▶ line-service  http get /api/lines/{code}   50 ms
  │  └─ railway.trip-events send                         112 ms
  └─ notification-service  railway.trip-events process   181 ms   (async, same trace)
  ```
* Spring Security observations are disabled (`management.observations.enable.spring.security=false`): they produced
  more than 95 % of all telemetry (2 span events per filter per request).
* Sampling is 100 % for the demo. Use `TRACING_SAMPLING=0.1` (or tail-based sampling) under real traffic.

## API summary

| Method | Path | Role |
|---|---|---|
| POST | `/auth/realms/railway/protocol/openid-connect/token` (Keycloak) | client credentials |
| GET | `/api/stations`, `/api/stations/{code}` (ETag), `/batch?codes=` | any |
| POST/PUT(If-Match)/DELETE, PATCH `/{code}/active` | `/api/stations…` | OPERATOR |
| GET | `/api/lines` (`?status=`, `?station=`), `/api/lines/{code}` | any |
| POST/PUT/DELETE, PATCH `/{code}/status` | `/api/lines…` | OPERATOR |
| GET | `/api/trains`, `/api/trips` (`?status=`, `?line=`), `/api/trips/{id}` | any |
| POST/PATCH | `/api/trains`, `/api/trips`, `/{id}/depart` `/position` `/delay` `/arrive` `/cancel` | DISPATCHER |
| GET | `/api/notifications` (`?limit=`, `?severity=`), `/trips/{id}`, `/lines/{code}` | any |

## Known limitations / next steps

* The private CA is for local use. In production use certificates from your PKI or ACME (the edge certificate from a
  public CA), and rotate them.
* Gateway → service HTTP is plain inside the Docker network. A service mesh (mTLS) would encrypt and authenticate it too.
* Volumetric DDoS (bandwidth exhaustion) can't be stopped by anything on the same host. Put a CDN / scrubbing
  service (Cloudflare, AWS Shield, …) in front of the edge in production.
* Secrets live in `.env`. In production use a secret manager (Vault, cloud KMS) and rotate them.

## Data sources

The seed data for the Una railway (stations, lines, line kilometres) is built from public sources:

* Station coordinates: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, available under the
  [Open Database License (ODbL)](https://opendatacommons.org/licenses/odbl/). Stops that OpenStreetMap doesn't map
  are placed by line kilometre between mapped neighbours and marked as estimated.
* Line kilometres and line status: German Wikipedia, "Bahnstrecke Novi Grad–Knin".

## License

The code is released under the [MIT License](LICENSE). The OpenStreetMap-derived seed data stays under the ODbL
(see [Data sources](#data-sources)).
