# Contract between the core and the worker

What the core (`automata`) and the worker (`automata-worker`: orchestrator, connectors, SDK) agree on. It was written from the code of both repos, not from memory, and the parts that can be checked by a test are:

- **JSON shapes**: the core's tests (`src/test/java/com/automata/contract`) write each payload with the application's own code and Jackson set-up and compare it with the samples in `src/test/resources/contract`. The worker keeps a copy of the same samples in `contract/samples` and parses them with its own types (parser, queue, poller, informer, both connector builders). A renamed field fails one side's test.
- **State tables** below: `StateTableContractTest` computes them from `JobStateTransitions` and compares them with this file, so edit the tables only together with the code.

The two sample directories must be kept equal by hand (`diff -r src/test/resources/contract ../automata-worker/contract/samples`); the worker's `details-file-resolved.json`, `details-file-sqlmap.json`, `details-file-nuclei.json` and `details-file-nuclei-custom.json` are its own and have no copy here. Whatever is marked **not checked** is described from reading the code only.

## 1. Flow of a job

1. The user creates a draft job. The core builds `details/{id}.json` and `data/{id}.jsonl` in the `job-configuration` bucket asynchronously (`configFileStatus` PREPARING → READY).
2. The user prepares it (`DRAFT` → `TOQUEUE`). Every 60 s the scheduler picks the `TOQUEUE` jobs that fit the rate limits, publishes one queue message per job and sets them `QUEUED`. The publish happens inside the same transaction as the state change, on purpose: delivery is at-least-once, duplicates are accepted.
3. An orchestrator takes one message when it is idle, creates `TEMP_DIR/job-{id}`, downloads the two files, polls once, starts the connector for the routine, reports `RUNNING` and only then acks the message.
4. While the job runs the orchestrator polls the core, forwards what the user requested (pause, resume, cancel) to the connector over a unix socket, and reports every state the connector reports.
5. At the end the orchestrator uploads the result (only for `FINISHED`) and reports the final state. The user downloads the result from the core.

## 2. Queue (RabbitMQ)

| | |
|---|---|
| Exchange | `automataDirectExchange`, direct (declared by the core) |
| Queue | `jobs.http.queue`, durable, argument `x-max-priority` = 2 (declared by the core **and** by every orchestrator; the broker refuses a declaration that differs, so a mismatch stops the orchestrator at startup) |
| Binding / routing key | `jobs.http.ready` |
| Message | persistent, `application/json`, body `{"jobId": 42, "routineKey": "fuzz"}` |
| Priority | 2 for an eager job, 1 otherwise |
| Worker side | `RABBITMQ_QUEUE` must name this queue. The orchestrator pulls one message at a time (`basic.get`), only when idle, and acks it after it reported `RUNNING` or when it needs no more attempts. A crash before that redelivers it. |

The core's constants are `HttpJobRabbitMQConfig.QUEUE / ROUTING_KEY / MAX_PRIORITY`; the worker's are `queueDurable` and `queueArguments()` in `orchestrator/internal/queue/consumer.go`. Change both together.

The orchestrator ignores the message properties and reads only the body. `routineKey` selects the connector through the worker's `routine-worker-mapping.json` (`fuzz` → `ffuf-connector`, `masser` → `masser-connector`, `sqlmap` → `sqlmap-connector`, `nuclei` → `nuclei-connector`); an unmapped key makes the orchestrator report `FAILED`.

## 3. Object storage (S3 API, RustFS)

The core writes with its own credentials. The orchestrator uses `RUSTFS_JOBS_BUCKET`, `RUSTFS_RESULTS_BUCKET` and `RUSTFS_WORDLISTS_BUCKET`, which must be `job-configuration`, `job-results` and `wordlists` (the core's `WORDLISTS_BUCKET`).

| Object | Written by | Read by |
|---|---|---|
| `job-configuration/details/{jobId}.json` | core | orchestrator → connector |
| `job-configuration/data/{jobId}.jsonl` | core | orchestrator downloads it; masser, sqlmap and nuclei read it |
| `job-results/{jobId}.result` | orchestrator | core (`GET /api/jobs/http/{id}/result`) |
| `wordlists/{wordlistId}` | core (on `POST /api/wordlists`) | orchestrator, see 3.5 |

### 3.1 Details file

The core writes it with the application's Jackson mapper (`FAIL_ON_UNKNOWN_PROPERTIES` off, `WRITE_DATES_AS_TIMESTAMPS` off); a `null` is written as `null`. Samples: `details-file.json` (with a session) and `details-file-without-auth.json`.

| Field | JSON | Notes |
|---|---|---|
| `jobId` | number | |
| `routineKey` | string | |
| `rate` | number or `null` | requests per second; the worker reads `null` as 0, which ffuf and masser take as no limit, sqlmap refuses (`FAILED`, `INVALID_CONFIG`) and nuclei raises to 1 (nuclei caps it at 150) |
| `verbosity` | `SUMMARIZED` \| `NORMAL` \| `VERBOSE` | masser gets it as `-verbosity`; ffuf, sqlmap and nuclei ignore it |
| `wordlists` | array of `{id, name, sha256, sizeBytes}` | ordered by `id`; may be empty; `name` may be `null`. The orchestrator downloads each one (3.5) and gives the connectors local paths, see below. ffuf needs exactly one and reports a job with none or more than one as `FAILED` (`INVALID_CONFIG`) (masser takes all of them; nuclei uses them only as payload files of a custom template, `wordlist-<n>.txt` being the n-th in this order, and refuses them on built-in templates) |
| `auth` | object or `null` | only narrow jobs of a tenant with a stored session (its `session`, headers, cookies and query parameters, written by the user or by the login agent; the nested shape below is built from the flat session of the tenant); the worker treats `null` as no headers, cookies or query parameters |
| `auth.data.headers`, `.cookies`, `.queryParameters` | arrays of `{"key", "value"}` | the worker uses headers and cookies; **query parameters are never applied by either connector** |
| `auth.lifeTimeInSeconds`, `auth.populatedAt` | ISO-8601 instant strings | the worker keeps them as strings and never reads them |
| `targetType` | `REQUEST` \| `HOST` | `HOST` for single/multiple host selectors; the worker does not read it |
| `genericConfig.matchAndReplace` | array of `{targetType, rule, targetKey, value}` | `targetType` is `HEADER` only; `rule` is `ADD` \| `REPLACE` \| `DELETE` |
| `customConfig` | any JSON, or `null` | checked by the core against the routine's `configSchema` when the job is created, see 3.3 |

The file holds credentials (`auth`). All the buckets are private: the core and the orchestrator sign their requests with the RustFS credentials.

The connectors never see `wordlists`: before it starts one, the orchestrator rewrites its copy of the file in the job directory so that it has `wordlistsPaths` (an array of absolute local paths, in the order of `wordlists`) instead of `wordlists`. Everything else in the file is kept as it is. The worker's own sample of that form is `details-file-resolved.json`.

Match-and-replace as the worker applies it: for `HEADER` and a rule other than `DELETE` it adds the header `targetKey: value`. `ADD` and `REPLACE` therefore behave the same (they do not replace an existing header of the request), and **`DELETE` is accepted by the core and ignored by both connectors**.

### 3.2 Data file

JSON Lines, UTF-8, one object per line, written with a plain `ObjectMapper`. Samples: `data-requests.jsonl`, `data-hosts.jsonl`.

| Job kind | Line | Notes |
|---|---|---|
| Narrow job on requests | `{"requestId": 7, "base64Request": "..."}` | the raw HTTP request (request line, headers, body) encoded as UTF-8 text and then Base64; this re-encoding of the bytes as text is a known deviation of the bytes-only rule |
| Narrow job on one host, wide job | `{"hostId": 3, "host": "example.com", "scope": "FQDN"}` | `scope` is `FQDN` or `WILDCARD` |

The orchestrator downloads it. masser gets its path (`masser -requests <file>`). ffuf does not read it at all; it takes its request from `customConfig.rawRequestBase64`. The sqlmap connector parses it (`connector/internal/httptargets`): it needs exactly one request line, whose `requestId` goes into the result and whose `Host` (or absolute-form target) is the only host the requests of its `customConfig` may name (3.3); the request of the line itself is not sent. The nuclei connector parses it too: on built-in templates every line (request or host) becomes a target URL (`scheme://<Host><request target>` or `scheme://<host>/`, the scheme from `customConfig.scheme`); with a custom template it needs exactly one line, whose host is the only one the template may name and whose `requestId`/`hostId` goes into the result. A host with a wildcard (`*.example.com`) is refused (`INVALID_CONFIG`). **Not checked:** that `masser` reads exactly these line shapes (its source is not part of either repo).

### 3.3 `customConfig` per routine

The core checks it when a job is created (narrow, wide and AI jobs): if the routine has a `configSchema` (JSON Schema, draft 2020-12, given when the routine is created or patched) the `customConfig` has to satisfy it, otherwise the creation is answered with 400 and the list of violations. A routine without a `configSchema` is not checked. **The flag enums of the schema of `fuzz` and `masser` have to equal `allowedFlags` of the worker connectors, and those of `sqlmap` and `nuclei` the allowed keys of `newFlagSet` in `connector/cmd/connectors/<tool>/flags.go`; nothing checks this automatically, so change them together.**

The connector of the routine is still the one that parses it; all ignore unknown fields and reject a flag outside their allow-list (ffuf and masser: `Unknown flag provided in custom config`; sqlmap names the flag, never its value, and also checks each value). A `customConfig` that can not be used (wrong shape, unknown flag, a request that is not Base64) makes the connector report the job `FAILED` with the reason.

**Targets** is what the connector can take from the data file; the routine's `allowedTargets` must not name more. **Result** is what the connector writes as `{jobId}.result`; it sets the routine's `resultContentType`.

| Routine | Shape | Becomes | Targets | Result |
|---|---|---|---|---|
| `fuzz` (ffuf) | `{"rawRequestBase64": "<base64>", "flags": [{"key": "-mc", "value": "200"}]}` | `-request <file in the job dir>` (the decoded bytes) and `<key> <value>` for each flag | none: the data file is not read, the one request comes from `rawRequestBase64` | ffuf's `-o` file in its default JSON format (`-of` is not allowed): `JSON` |
| `masser` | `{"flags": [{"key": "-n", "value": "5"}]}` | `<key> <value>` for each flag | requests: the data file is passed as `-requests` (not checked: host lines, see 3.2) | masser's `-output` file (format not checked here; its source is not part of either repo) |
| `sqlmap` | `{"scheme": "https", "rawRequestBase64": "<base64>", "secondOrderRequestBase64": "<base64>", "flags": [{"key": "-p", "value": "id"}, {"key": "--banner", "value": ""}]}`; `rawRequestBase64` is required, `secondOrderRequestBase64` optional, `scheme` `http` or `https` (missing: `https`) | `-r <file>` (the decoded bytes, unchanged: a `*` marks an injection point), `--second-req <file>` when given, `--force-ssl` for `https`, `<key>` for a switch (value `""`) and `<key> <value>` otherwise | one request (`SINGLE_REQUEST`): the data file must have exactly one request line; it gives the `requestId` and the host, and both `customConfig` requests must be on that host (`Host` header and absolute-form target, port included, case ignored), otherwise `FAILED` (`INVALID_CONFIG`) | the connector's envelope `{"tool": "sqlmap", "target": {"requestId": 7}, "results": [<sqlmap's report data entries>], "meta": {"exitCode", "success", "errors": [<sqlmap's errors>], "sqlmap": {<report meta>}}}`: `JSON`. "Not injectable" and an unreachable target are a `FINISHED` job without results, the reason in `meta.errors`; a run that stops before the scan (sqlmap refused an option or the request) is `FAILED` (`TOOL_EXIT`) with sqlmap's message |
| `nuclei` | `{"scheme": "https", "tags": ["cve"], "severity": ["critical"], "type": ["http"], "templateIds": ["CVE-2024-1234"], "customTemplate": {"name": "my-check", "yamlBase64": "<base64>"}, "flags": [{"key": "-timeout", "value": "15"}]}`. **Either** built-in templates, chosen with `tags`, `severity` (`info`, `low`, `medium`, `high`, `critical`, `unknown`), `type` (`http`, `headless`), `templateIds` (string lists) and the flags `-templates`, `-workflows`, `-exclude-templates` (paths inside the image's template bundle), `-author`, `-template-condition` — at least one of them is required; **or** one custom template, `customTemplate`, which excludes all of those (and `-attack-type`). `scheme` `http` or `https` (missing: `https`); `dast` is refused; the flags `-tags`, `-severity`, `-type`, `-template-id` are refused (use the fields). The custom template must be one self-contained YAML template of at most 64 KB with only `http` and `headless` blocks; every address in it (`path` URLs, raw request lines, `Host` headers, `@Host` annotations, headless `navigate` URLs) must name the data-file line's host with a literal `scheme://host[:port]`; no `fuzzing`, `unsafe`, `race`, `redirects`, `protocol-redirects`, `max-redirects` above 10, payload file paths (only inline lists or `wordlist-<n>.txt`) or aggression-level payloads; its `http` blocks may plan at most `min(max(rate,1),150) × 86,400` requests; it must pass `nuclei -validate` | built-in: `-list <file of target URLs> -input-mode list`, the selection flags, `-exclude-tags rce,file-upload,fileupload,intrusive,dos,bruteforce` and `-exclude-type tcp,javascript,ssl,dns,websocket,whois,code,file` (the job's own values are added to these), `-templates <bundle>` unless the job names `-templates` or `-workflows`; custom: `-templates <the template file> -enable-self-contained` (and `-headless` for a headless block) with no target; `<key>` for a switch and `<key> <value>` otherwise | built-in: one or more requests or hosts (`SINGLE_REQUEST`, `MULTIPLE_REQUESTS`, `SINGLE_HOST`, `MULTILPLE_HOSTS`); custom: exactly one (`SINGLE_REQUEST`, `SINGLE_HOST`), otherwise `FAILED` (`INVALID_CONFIG`) | the connector's envelope `{"tool": "nuclei", "results": [<nuclei's findings, in nuclei's order>], "meta": {"exitCode", "severityCounts": {"critical", "high", "medium", "low", "info", "unknown"}}}`: `JSON`. Built-in: no `target`; each finding carries `requestId` or `hostId` and is repeated once per target it belongs to (its `url` field, else the targets on its scheme, host and port); one that matches no target has neither and is counted in `meta.unattributed`. Custom: `target` is the data-file line, each finding's `template-path` is `custom:<name>` and `meta.customTemplate` is `{"name"}`; its `template-id`, name and severity are the user's own. Nothing found or an unreachable target is a `FINISHED` job without results; a custom template that fails `nuclei -validate` is `FAILED` (`INVALID_CONFIG`) with nuclei's message; a nuclei exit code other than 0 is `FAILED` (`TOOL_EXIT`) with nuclei's last error lines |

Always passed by the connector: ffuf `-o <result> -w <the wordlists path> -rate <rate> -noninteractive`, `-b` for cookies, `-H` for headers; masser `-requests <data file> -output <result> -rate <rate>`, `-verbosity`, one `-wordlist` per wordlist, `-C` for cookies, `-H` for headers; sqlmap `-r <file> --batch --non-interactive --output-dir <dir> --report-json <file> -v 1 --disable-coloring --no-logging --risk 1 --threads <N> --delay <D>` with `N` = `rate` capped at 10 (1 when the job passes `--csrf-token`) and `D` = `N`/`rate` seconds, so at most `rate` requests per second; `--technique BEUTQ`, `--time-sec 5` and `--timeout 30` unless the job passes them; `-H "Cookie: <the auth cookies>"`, which replaces the `Cookie` header of the request, and one `-H` per auth header and match-and-replace header, which replaces a header of the same name in the request. The allow-lists are `allowedFlags` in the ffuf and masser `builder.go`, and the typed list of `connector/cmd/connectors/sqlmap/flags.go` (value ranges, enums, the tamper scripts of the image, URLs on the job's host; stacked queries (`S`), `--risk` other than 1, `--time-sec` above 5, `--eval`, out-of-band and data-dumping flags are refused). nuclei: `-output <file> -jsonl -silent -no-color -rate-limit <min(max(rate,1),150)> -no-stdin -restrict-local-network-access -disable-update-check -no-interactsh` (no out-of-band checks), `-system-chrome` together with `-headless`, `-H "Cookie: <the auth cookies>"` and one `-H` per auth header and match-and-replace header, and the defaults `-bulk-size 10 -concurrency 10 -payload-concurrency 4 -probe-concurrency 4 -headless-bulk-size 2 -headless-concurrency 2 -timeout 20` unless the job passes them; its typed allow-list is `connector/cmd/connectors/nuclei/flags.go` (ranges, durations, enums, the bundle's tags, bundle paths; code, file, fuzzing, out-of-band, `-include-tags`/`-include-templates`, redirects to any host, proxies, updates, exports and a remote browser (`-cdp-endpoint`) are refused). Everything is described in the worker's `docs/connectors/nuclei.md`.

### 3.4 Result

`{jobId}.result` is whatever file the connector handed over, uploaded unchanged: the tool's own file for ffuf and masser, the connector's JSON envelope for sqlmap and nuclei (3.3). Only a `FINISHED` job has one. A `FAILED`, `CANCELED`, `SELFTERMINATED` or `LOSTCONTACT` job has none; the reason of a failure is stored with the job (`failureMsg`, cut to 500 characters, with its `failureCategory`).

### 3.5 Wordlists

A wordlist is created by `POST /api/wordlists` (multipart: part `file`, at most 512 MB, and a JSON part `metadata` with the optional `name` and `vulnIds` and the mandatory `smallDescription` (at most 500 characters) and `payloadContentDescription` (at most 2000)). The core reads the file once and stores its SHA-256 (lower case hex), size in bytes and number of lines, and uploads it to the `wordlists` bucket under the key `{wordlistId}`. The file of a wordlist never changes (no route replaces it), so an object is the content `sha256` says for as long as the wordlist exists; a wordlist with the same file as an existing one is refused (409). The core refuses to delete a wordlist that a job refers to (409).

The orchestrator, after the initial poll says the job may start and before it starts the connector:

1. takes the `wordlists` of the details file;
2. for each one, uses the cached file `<WORDLIST_CACHE_DIR>/<sha256>` when it exists with `sizeBytes` bytes, otherwise downloads `wordlists/{id}`, checks the SHA-256 and the size, and keeps it under that name (written to a temporary name and renamed, so a half file is never used);
3. keeps the files of the job in the cache while the job runs, and removes the least recently used other files while the cache is over `WORDLIST_CACHE_MAX_BYTES` (1.5 GB by default; one job whose wordlists alone are bigger still runs). There is no time limit on cached files;
4. rewrites the details file as described in 3.1.

A wordlist that cannot be downloaded, or does not match its `sha256` or `sizeBytes`, fails the job as `PREPARATION` (the message names the wordlist). The cache key is the hash, so a cached file is never stale and no check against the core is needed.

## 4. HTTP

Both endpoints are under `/api/external/jobs/http`. There is no authentication.

### 4.1 Poll: `GET /poll/{jobId}`

Answer 200 `{"requestedState": "PAUSED"}` (sample `poll-response.json`). `requestedState` is the state the user asked for, or the job's current state when nothing is requested, so every state name can come back, including `QUEUED` and `LOSTCONTACT`. Every poll records `lastWorkerContactAt`. An unknown job answers 404.

Worker: the first poll before starting decides what to do (`QUEUED` → start, `CANCELED` → report `CANCELED`, anything else → the message is stale or a duplicate, skip without a report; a failed poll → report `FAILED`). While the job runs the poller sends a state to the connector only when it differs from the last one it sent; a failed poll is skipped silently. `LOSTCONTACT` makes the orchestrator terminate the tool without reporting.

### 4.2 Report: `POST /update/{jobId}`

Body (sample `update-request.json`): `{"jobId": 42, "newState": "FAILED", "message": "...", "failureCategory": "INVALID_CONFIG"}`. The job is the one in the path; `jobId` in the body is ignored. `newState` is required: a body without it is answered with a 400 (`newState must not be null`). `message` is kept (cut to 500 characters) as the failure message, and `failureCategory` as the failure category, only for `FAILED` and `SELFTERMINATED`, and only the first time. `failureCategory` is optional: it is sent with a failure only and left out of every other report (the worker omits it when empty).

`failureCategory` says what kind of failure it was, so a reader knows what to do next; the message says what happened. The core reads a name it does not know, or a failure reported without a category, as `UNKNOWN` (stored and returned as `failureCategory` of the job responses; a job that did not fail has none).

| Category | Reported by | When |
|---|---|---|
| `PREPARATION` | orchestrator | the work directory could not be created, the details and data files could not be downloaded, a wordlist could not be downloaded or did not match its hash, or the routine key has no mapping |
| `POLL` | orchestrator | the first poll of the core failed |
| `INVALID_CONFIG` | connector | the job details could not be parsed or turned into a command (unknown flag, not exactly one wordlist for ffuf, a `customConfig` the connector can not read) |
| `TOOL_START` | orchestrator, connector | the connector or the tool could not be started, or the connector did not connect to the sockets in time |
| `TOOL_EXIT` | connector | the tool ran and exited with an error |
| `RESULT` | orchestrator | the job finished without a result file, the file is missing, or it could not be uploaded |
| `UNKNOWN` | orchestrator, core | nothing more is known: a worker that reports no category, a heartbeat timeout, a worker shut down during a job, or a failure the core records itself (`LOSTCONTACT`) |

| Status | When | Worker |
|---|---|---|
| 204 | accepted (a repeated report of the current state, except `RUNNING`, is accepted and changes nothing) | done |
| 400 | the body can not be read: not JSON, or a state name the core does not have (such as the old `TERMINATED`) | not retried, logged and dropped |
| 404 | unknown job | not retried |
| 409 | the move is not allowed (section 5), or the job was changed at the same time (optimistic lock) | not retried, logged and dropped |
| 5xx | any other error | retried: 5 attempts, 1 s doubling up to 30 s, 10 s timeout per request |
| network error / timeout | | retried the same way |

The 400 is not specific to this endpoint: `GlobalExceptionHandler` maps `HttpMessageNotReadableException` to 400 for every endpoint of the core.

A report is accepted only for the moves in section 5. An accepted report sets `currentState`, clears `requestedState` and records `lastWorkerContactAt`.

## 5. States

<!-- states list, checked by a test: one line per state of JobState, in order -->

- `DRAFT` — created, files being prepared or ready
- `TOQUEUE` — prepared by the user, waiting for the scheduler
- `SCHEDULED` — reserved, never assigned by the code today
- `QUEUED` — message published, no worker has started it
- `RUNNING` — a worker reported it started
- `PAUSED` — the worker paused it on the user's request
- `CANCELED` — the user canceled it (the worker confirmed it, unless it was not yet queued)
- `FINISHED` — ended with a result
- `FAILED` — ended with an error, the message says why
- `SELFTERMINATED` — the worker ended the job itself (timeout, connector crash, the worker was shut down)
- `LOSTCONTACT` — set by the core when no worker was heard about a `RUNNING`/`PAUSED` job for 30 minutes (`HttpJobStateService.LOST_CONTACT_AFTER`)

### 5.1 What a worker may report

Anything not in the table is answered 409. The states `DRAFT`, `TOQUEUE`, `SCHEDULED`, `QUEUED` and `LOSTCONTACT` can never be reported. "Needs a user request" means the job's `requestedState` must already be the reported state.

<!-- worker-reports:start -->
| From | Reports | Needs a user request |
|---|---|---|
| QUEUED | RUNNING | no |
| QUEUED | CANCELED | yes |
| QUEUED | FAILED | no |
| QUEUED | SELFTERMINATED | no |
| RUNNING | PAUSED | yes |
| RUNNING | CANCELED | yes |
| RUNNING | FINISHED | no |
| RUNNING | FAILED | no |
| RUNNING | SELFTERMINATED | no |
| PAUSED | RUNNING | yes |
| PAUSED | CANCELED | yes |
| PAUSED | SELFTERMINATED | no |
<!-- worker-reports:end -->

### 5.2 What the user and the core do

The user only changes `currentState` while no worker holds the job (prepare, cancel of a draft or before queueing); otherwise the user sets `requestedState` and the worker carries it out the next time it polls. `-` means the field becomes empty. Endpoints are under `/api/jobs/http`.

<!-- actions:start -->
| Action | From | Current becomes | Requested becomes |
|---|---|---|---|
| prepare | DRAFT | TOQUEUE | - |
| pause | RUNNING | RUNNING | PAUSED |
| resume | PAUSED | PAUSED | RUNNING |
| cancel | DRAFT | CANCELED | - |
| cancel | TOQUEUE | CANCELED | - |
| cancel | QUEUED | QUEUED | CANCELED |
| cancel | RUNNING | RUNNING | CANCELED |
| cancel | PAUSED | PAUSED | CANCELED |
| lose contact | RUNNING | LOSTCONTACT | - |
| lose contact | PAUSED | LOSTCONTACT | - |
<!-- actions:end -->

Also: the scheduler moves `TOQUEUE` → `QUEUED` when it publishes the message (a bulk update in `HttpJobsSynchronizationService`, not in `JobStateTransitions`); canceling a `SCHEDULED` job answers 501; `pause` and `resume` answer 409 while the requested state is `CANCELED` (a cancel can't be undone), a repeated pause or resume is accepted, and `cancel` replaces a pending pause or resume; the user endpoints are `queue`, `pause`, `resume`, `cancel`.

## 6. Delivery and failure rules

- Delivery is at-least-once. A job can be delivered twice; the first poll protects against starting it twice (only a job still `QUEUED` is started). A repeated `RUNNING` report is rejected with 409 and logged.
- If the orchestrator cannot report a state after the retries, the report is dropped and logged. A `RUNNING`/`PAUSED` job without any contact for 30 minutes becomes `LOSTCONTACT`; a `QUEUED` job is never reaped.
- A `FINISHED` report is sent only after the result was uploaded (with retries); if there is no result file or the upload fails, `FAILED` is reported instead.
- The orchestrator runs one job at a time, in `TEMP_DIR/job-{id}`, which is removed when the job is over (it holds the details file, with credentials).
- A worker that receives `SIGTERM` during a job ends the tool and reports `SELFTERMINATED` (category `UNKNOWN`, message `the worker was shut down`); one that is still preparing the job (before `RUNNING` was reported) puts the message back on the queue without a report, so another worker takes it. A worker killed without warning (`SIGKILL`, a host crash) reports nothing, and the job becomes `LOSTCONTACT` after 30 minutes.

## 7. Known gaps of the contract

Not changed here, listed so nobody assumes otherwise (details in `.claude/components-code-review.md`):

- The core and the orchestrator both hold the full (root) RustFS credentials. A user cancel during a wordlist download is only applied by the first poll after the job has started.
- No version field in any payload; compatibility is only checked by the sample tests.
- `auth.data.queryParameters` and the match-and-replace `DELETE` rule are not applied by the connectors.
- The HTTP endpoints have no authentication.
