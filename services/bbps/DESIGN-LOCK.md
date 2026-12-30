# DESIGN-LOCK — `services\bbps\` rewrite

> Agreed 2026-12-26. Any change to this document needs explicit user approval.
> Byte-compat baseline: today's legacy service (verified live where marked ✅).

## 1. Working rules (user directives)
1. **One API at a time**: implement → write tests → `mvnw test` green → verify byte-compat → only then next API. Never batch APIs.
2. **Test cases for every method** (service, crypto, controller, filter, handler) — written with the code, not after.
3. **Sonar + Swagger (springdoc) = final phase** — code kept sonar-clean and annotation-ready from day one (no secrets in code, no System.out, small methods, javadoc on public API).
4. Legacy `BBPS_UPDATED` is **read-only reference**. PII/secrets never inline in docs; real secrets live only in git-ignored `docker/.env`.

## 2. Stack (locked)
| Choice | Value | Why |
|---|---|---|
| Boot / Java | **3.2.0 / 17** | same as legacy pom → same runtime behavior, same D8 Corretto 17 image |
| Build | **Maven + wrapper** (`mvnw`, copied from legacy) | no local Maven install needed |
| Package root | `com.billavenue.bbps` | new clean tree; artifact `com.billavenue:bbps-service` |
| JWT | **jjwt 0.11.5** exactly | same token format → existing frontend sessions keep validating |
| DB | existing **`bbpsdb`** (PG15), **Flyway baseline**, `ddl-auto=validate` | user decision: users/txn history survive; schema version-controlled |
| Tests | **H2 (PostgreSQL mode) + Flyway V1**, spring-boot-starter-test, MockMvc | no local Docker → no Testcontainers |
| Envelope | legacy `ApiResponse{success,message,data,error}` (incl. `error:null`) | byte-compat |
| Secrets | env-only (`JWT_SECRET`, `JWT_EXPIRATION`, `ENCRYPTION_SECRET_KEY`, `SPRING_DATASOURCE_*`) | standing rule |

## 3. Byte-compat pins (verified against live `ind1ape.com` 2026-12-26 unless noted)
1. **Dates serialize as arrays**: `createdAt: [2026,10,27,15,28,30,243553000]` ✅ — because legacy uses a **raw `new ObjectMapper()` + `JavaTimeModule()`** (WRITE_DATES_AS_TIMESTAMPS stays true; Boot's auto-config backs off). → `JacksonConfig` must replicate the raw mapper; **do not** let Boot build the mapper.
2. **`password` is present** in `GET/PUT /api/v1/users/{id}` data (entity leak). Replicate (removal = later hardening, not this rewrite).
3. Envelope keys always present incl. `"error": null`; message strings exact (`"User fetched successfully"`, `"Login successful"`, …).
4. **Auth = permitAll** (`SecurityConfig.anyRequest().permitAll()`); JWT filter populates context opportunistically, **never rejects** (JwtAuthenticationFilter.java:33-36).
5. JWT: HS256, key = `jwt.secret.getBytes()` raw, claims `userId` + subject=email, exp = `jwt.expiration` ms.
6. Field encryption: `Cipher.getInstance("AES")` (ECB/PKCS5) on **first 16 chars** of `encryption.secret-key` → existing `encrypted_aadhaar/encrypted_pan` values stay decryptable.
7. Status codes: `BillAvenueException`→400 `ApiResponse.error(msg)`; `ConstraintViolationException`→400 `"Validation failed: …"`; upstream 4xx passthrough / 5xx→500; **200-on-error** kept on complaints/validation/prepaid routes (BEHAVIOR-MAP §1).
8. Messages: login failures → 400 `"Invalid email or password"` / `"Account is inactive"`; register dup → `"Email already registered"` / `"Phone number already registered"`; missing user → `"User not found with ID: {id}"`.
9. CORS: `*` origins/headers, GET/POST/PUT/DELETE/OPTIONS, credentials off, maxAge 3600.
10. Actuator `health,info`, `show-details=always` (watchdog depends on `/actuator/health` → `"status":"UP"`).

## 4. Approved deviations 🔧 (from README blueprint — NOT byte-compat, deliberate)
- Body-validation (`@Valid`) failures and malformed JSON: legacy 500 → **400** `ApiResponse.error("Validation failed: …")`.
- Catch-all handler: legacy leaks `ex.getMessage()` → **generic** `"An unexpected error occurred"` + full stack in log.
- Timeouts: legacy 60/120 s → **300 s** for BillAvenue calls (spec §300±15) — lands with slice 2.
- `/api/debug/*` dropped entirely; dead `BillPaymentController` not reproduced.

### 4.1 Legacy quirk REPLICATED (discovered 2026-12-26, not a deviation)
`UserService.updateUser` decrypts the managed entity **after** `save()`, so
Hibernate's commit-flush persists the **plaintext** PAN/Aadhaar; the next `GET`
then fails best-effort decrypt and returns `""` for both fields.
- Live evidence: all 4 existing rows are ciphertext (no legacy caller ever used PUT);
  identical code path in our Boot 3.2/Hibernate 6 run reproduces plaintext-on-update.
- **Decision: replicate (compat first).** Response bytes are identical either way
  on the PUT itself; only a subsequent GET differs (`""` vs plaintext).
- ⚠️ Security note for a later hardening phase: one-line fix = flush ciphertext
  before decrypting (`saveAndFlush` or decrypt a copy) — would change only the
  GET-after-PUT response. Do NOT change without user approval.

## 5. Flyway strategy (bbpsdb has **no** `flyway_schema_history` — verified count=0)
- `baseline-on-migrate=true`, `baseline-version=1` → prod baselines (existing 12 tables untouched, V1 skipped).
- Migrations are `CREATE TABLE IF NOT EXISTS` → **run for real in H2 tests**, no-op in prod; new tables arrive per slice (V2 = biller_info…, etc.).
- `V1__users.sql` mirrors the live `users` table (columns verified via psql 2026-12-26: id/active/created_at/email/encrypted_aadhaar/encrypted_pan/name/password/phone_number/role/updated_at + unique email & phone).
- `ddl-auto=validate` in prod (fallback `none` if validation proves too strict during cutover); tests: same migrations on H2.

## 6. Slice status
- ✅ 0 = scaffold + `GET /api/v1/billavenue/health` — **DONE 2026-12-26**
- ✅ 1 = auth (`register`,`login`) + users (`GET`,`PUT /api/v1/users/{id}`) — **DONE 2026-12-26**;
  byte-compat verified by 81 green tests (MockMvc pins on live-probed values: array
  timestamps, entity leak, exact messages, permitAll) + jar builds (`bbps-service-1.0.0.jar`)
- ✅ 2 = Biller Info/MDM (`GET/POST/DELETE /biller-info/*`, `GET /test/biller-info`) — **DONE 2026-12-26**;
  134/134 tests green (53 new) + **byte-compat verified against live legacy**: our cache-hit
  bodies are byte-identical to `ind1ape.com` responses for `biller-info/{id}` and
  `biller-info/all` (fixtures from the real `raw_response` column + live-captured JSON in
  `src/test/resources/compat/`). Upstream MDM path covered by mocked-upstream unit tests
  (wire shape pinned: hex body, text/plain, URL query) — **live MDM call executed & verified
  2026-12-26**: `DUMMY0000DIG08` uncached → staging `mdmRequestNew` → 200/000; new jar on
  `127.0.0.1:8090` vs legacy `:8080` → 3 IDs + `/biller-info/all` all byte-identical.
  Flyway V2 = biller cache tables (`CREATE TABLE IF NOT EXISTS`).
- ✅ 3 = Bill Fetch (`POST /bill-fetch`, `GET /test/bill-fetch/{billerId}/{customerId}`) —
  **DONE 2026-12-27**; 177/177 tests green (43 new) incl. `BillFetchByteCompatTest`:
  our decrypt→JAXB→Jackson→envelope pipeline produces **byte-identical bodies to the live
  legacy responses for all 7 captured CU error probes** (BFR001/E001/E002/E011/E133/E136/UM001,
  fixtures from legacy docker logs + HTTP captures, synthetic PII only) and outbound request
  XML is byte-pinned against legacy-marshalled XML (minimal + frontend-shaped, F1 channel fix
  asserted against the forced-AGT legacy capture). Wire: form-urlencoded, NO query string,
  3× access-denied retry w/ fresh requestId, requestId=local 35-char id post-parse, auth-gated
  audit save (JSON columns). **Document fixes over legacy**: F1 honor client initChannel when
  ∈ 11-value set (doc element table; AGT default — frontend sends AGT → byte-identical today),
  F2 agentId → config, F3 device ip/mac defaults → config; test-route PII literals → config.
  CU-enforced validation proven live (E001/E002/E011/E133/E136/UM001) → no local checks.
  Flyway V3 = bill_fetch + bill_fetch_input_params + biller_response (no-op in prod).
- ✅ 8 = Bill Payment, money (`POST /bill-payment`, `POST /generate-payment-request`,
  `GET /transactions`) — **DONE 2026-12-27**; 230/230 tests green (53 new) incl.
  `BillPaymentByteCompatTest`: genreq + anonymous-transactions bodies **byte-identical to
  live legacy captures** (2026-12-27), payment responses byte-identical for success/E031/E049
  (legacy mapping of live-captured CU XML), outbound wire pinned (form fields
  accessCode/encRequest/requestId/ver/instituteId — no query string, XML propOrder,
  `<paymentRefId>` always present). **Document fixes over legacy**: P1 agentId literal →
  config, P2 device ip/mac literals → config, P3 doc 997 `paymentRefId` always marshalled
  (frontend flow unchanged → byte-identical). Retry = **SAME requestId** (idempotent).
  SMS = env-gated Twilio, no-op when creds unset (legacy placeholder creds never sent).
  `@Transactional(readOnly=true)` on `/transactions` (`open-in-view=false`; legacy used OSIV).
  Flyway V4 = bill_payments + bill_payment_input_params (legacy constraint names, no-op in prod).
- ✅ 4 = Transaction Status (`POST /transaction-status`,
  `GET /transaction-status/{trackType}/{trackValue}`) — **DONE 2026-12-27**;
  256/256 tests green (25 new: `TransactionStatusServiceTest` 10, `TransactionStatusControllerTest`
  6, `TransactionStatusByteCompatTest` 9 vs doc samples 2444–2696). **Live byte-identical vs
  legacy :8080** (success txnList + V4003 error + GET path, read-only probe 2026-12-27).
  Strict 1:1 legacy port: **single attempt** (no access-denied retry — legacy gap reported),
  **direct decrypt** (no `<ApiResponse>`/hex unwrap on this route — a wrapped/HTML body fails
  exactly like legacy), single `catch (Exception)` re-wraps even "Empty response received"
  with the `Failed to fetch transaction status: ` prefix (legacy line 97), no audit save,
  no validation (CU enforces doc 2473–2533). No new Flyway migration (read-only route).
- ✅ 5 = Complaints (`POST /complaints/register`, `POST /complaints/track`,
  `GET /complaints/track/{complaintId}`) — **DONE 2026-12-27**;
  293/293 tests green (37 new: `ComplaintServiceTest` 17, `ComplaintControllerTest`
  8, `ComplaintByteCompatTest` 8 vs doc samples 2720–2913, `FlywayComplaintsTableTest` 4).
  **Live byte-identical vs legacy :8080** (register CU-rejection + track POST/GET +
  biller-info/txn-status breakage checks, read-only probe 2026-12-27 — probe created
  0 rows). Key facts: **`ver=2.0`** on both complaint endpoints (doc 2710–2712 — the only
  route family that isn't 1.0); **200-on-error** controller contract kept (every handler
  catches → HTTP 200 + `ApiResponse.error(msg, err)` with message ≠ error — frontend
  depends on it, BEHAVIOR-MAP rows 16–18); legacy audit save is **not auth-gated**
  (no user lookup, table has no user_id — unlike fetch/payment) and only fires when the
  CU returns a `complaintId`; registration SMS env-gated Twilio, only when the request
  carries `customerMobile`, failures swallowed; **legacy quirk replicated**: DTO fields
  `customerMobile`/`fromDate`/`toDate` have no `@XmlElement` but `XmlAccessType.FIELD`
  marshals them anyway — the legacy "not sent to BillAvenue" comment is wrong; doc-only
  `<transactionDetails/>` dropped (no legacy field); single attempt, direct decrypt,
  no empty-body check (null body NPEs → wrapped like legacy), exceptions → controller
  200. Flyway **V5** = `complaints` mirror (no-op on live table, CHECK
  complaints_status_check preserved). No local validation (CU enforces doc 2729–2827).
- ✅ 5b = Complaint Dispositions (`GET /complaints/dispositions`, **additive** —
  legacy has no such route) — **DONE 2026-12-27**; 304/304 tests green (+11:
  `ComplaintDispositionControllerTest` 5, `FlywayComplaintDispositionsTest` 5,
  +1 no-local-validation guard in `ComplaintServiceTest`). **Flyway V6** =
  `complaint_dispositions` (code UNIQUE, 8 rows D11–D32 seeded verbatim from doc
  3010–3043 incl. the 3 parent groups; applied on live bbpsdb, 8 rows). Response
  `{code,name,parentDisposition}` in doc order; **register/track passthrough NOT
  validated against the table** (doc 3011–3012: code/parent are informational
  only; CU enforces the list — live: off-list → `V5005`), pinned by the
  off-list-disposition test. Frontend `RegisterComplaint.tsx` fetches the list on
  mount and falls back to the identical built-in array (legacy `:8080` answers
  500 for this route — fallback keeps the form working pre-cutover); `npm run
  build` green, new bundle `index-Dt1OH9l5.js` (source+dist changed — first edit
  under `BBPS_Frontend\` by explicit user directive, which supersedes the
  read-only rule for this file). Live: 200 on `:8090`, 500 on legacy `:8080`
  (proves additive), full byte-identical regression (complaints ×3, biller-info,
  txn-status).
- ✅ 6 = Bill Validation (`POST /bill-validation`) + Plan Pull
  (`POST /plan-pull`, `GET /plan-pull/{billerId}`) — **DONE 2026-12-27**;
  348/348 tests green (+44: `BillValidationServiceTest` 11, `PlanPullServiceTest` 11,
  `Slice6ByteCompatTest` 12 vs doc samples 3078–3458, `PlanPullControllerTest` 6,
  `BillValidationControllerTest` 4). **Live byte-identical vs legacy :8080** (validation
  nonexistent-biller → `VE006 "Biller ID invalid"`; plan-pull POST + GET returning real
  DISH00000NAT01 plan data; biller-info/txn-status/complaints breakage checks; read-only
  probe 2026-12-27). Key facts: validation = **form-urlencoded + ver=1.0** + empty-body
  check + direct decrypt (NO unwrap) + **200-on-error** (message ≠ error, BEHAVIOR-MAP
  row 19); plan-pull = **Biller-Info wire style** (query string `?accessCode=..&
  requestId=..&ver=1.0&instituteId=..` + raw text/plain ciphertext) + `<ApiResponse>`
  unwrap + legacy `<errorInfo>`/`<billerInfoResponse>` substring sniffing (incl. the
  copy-paste bug, replicated) + **no try/catch → 400** (message == error, rows 20–21);
  plan-pull billerId-size log sits OUTSIDE the try (null list → NPE → 500 generic,
  approved redaction); agentId default → `config.getAgentId()` (P1 pattern);
  `BillValidationRequest` keeps `@XmlType(propOrder)`; JSON key order = legacy
  declaration (2 pinned doc-vs-legacy gaps: planType-first, amountInRupees-as-string).
  **No new Flyway migration** (no new tables).
- ✅ 6b = CCF1 auto-calculation (doc 3563–3727) + Deposit Enquiry
  (`POST /deposit-enquiry`, **additive**) — **DONE 2026-12-27**;
  383/383 tests green (+35: `CCF1CalculationServiceTest` 6,
  `DepositEnquiryServiceTest` 10, `DepositEnquiryByteCompatTest` 9 vs doc
  samples 3777–3926, `DepositEnquiryControllerTest` 4,
  `BillPaymentServiceTest` +6). **Live-verified vs CU** (read-only probe
  2026-12-27): real response `000 / instituteId AF67 / currentBalance 0.00`;
  route absent on legacy :8080 (500 = additive proof); all 5 prior routes
  byte-identical; dispositions still additive. Key facts:
  - **CCF1**: `CCF1CalculationService` = legacy 1:1 port (flatFee 100,
    percentFee 1.2 → doc MDM example 3581–3582; +18% GST; **floor** per
    doc 3623–3624 — `10000 → 259` pinned; any failure → `"0"` legacy
    fallback) wired into `BillPaymentService.makePayment`: when the client
    sent **no** `amountInfo.CCF1` and billerId matches a doc category
    (NCMC Recharge `STAT*`, Prepaid Meter `*PREP*`, NPS `NATI*` — doc
    payment example 3644), the fee is auto-calculated into the tag;
    **a client-provided CCF1 always wins** (user decision 2026-12-27).
    Legacy's live path never auto-calculated (logic existed only in the
    commented-out v1 controller) → first live implementation, doc-driven.
  - **Deposit Enquiry**: **no legacy implementation exists** (grep: zero
    `enquireDeposit` code in BBPS_UPDATED) → doc-only additive route
    (`POST /api/v1/billavenue/deposit-enquiry`). Wire = `/billpay/` family:
    form-urlencoded (`accessCode, encRequest, requestId, ver=1.0,
    instituteId`), **no query string**, direct decrypt (NO `<ApiResponse>`
    unwrap), single attempt, empty-body → `Empty response received`;
    **no try/catch → HTTP 400** + `message==error` (user decision
    2026-12-27 — standard contract, NOT the 200-on-error quirk). Doc quirks
    pinned by tests: capital-D root `DepositEnquiryResponse`, the negative
    sample's unparseable `<ErrorMessage>…</errorMessage>` pair (lowercase
    mapped), doc-JSON-response sample omits `responseCode` (our JSON
    follows the XML contract), XML `<agents>` wrapper vs JSON flat array
    (`@XmlElementWrapper` satisfies both). No local validation (CU enforces:
    DR/CR 3822, date formats 3829–3861, id shapes 3796–3800).
  - `BillAvenueConfig.Endpoints` +`depositEnquiry = /enquireDeposit/fetchDetails/xml`.
  - **No new Flyway migration** (no new tables).
- ✅ 6c = the user's four fixes — biller categories + `/biller-info/full`,
  `paidAmount`, bill-validation NOT_SUPPORTED → 400, bill-fetch NOT_SUPPORTED → 400
  (+ `planDetailsType`) — **DONE 2026-12-28**; 404/404 tests green (+21 vs the
  prior 383; `@Test` recount = 382 before — noted). Key facts:
  - **Categories (fix 1)**: Flyway **V7** `biller_categories` seeded with the exact
    28 frontend categories from `PayBills.tsx:65-72` (sort_order 1–28; applied live:
    28 rows). Additive `GET /api/v1/billavenue/biller-categories` (message
    `Categories retrieved successfully`, sort order) + additive
    `GET /api/v1/billavenue/biller-info/full` → `BillerDetail` (billerId, billerName,
    billerCategory, billerAdhoc, billerPaymentExactness, billerFetchRequiremet [sic],
    billerSupportBillValidation, inputParams). **`/biller-info/all` stays byte-pinned**
    (live md5-identical new vs legacy). Save-path resolution:
    **MDM-wins → keyword fallback → `Uncategorized`**; unknown MDM category is
    auto-inserted (max(sort)+1, DataIntegrityViolation race ignored).
  - **paidAmount (fix 2)**: JSON-only field on `GeneratePaymentRequest` **and**
    `BillPaymentRequest` (`@XmlTransient` + `@JsonInclude(NON_NULL)` → generate
    byte-pin and XML wire untouched). generate: user amount overrides the selected
    option + clears `amountTags`; makePayment: overrides `amountInfo.amount` and
    creates the block when missing (currency default + CCF1 gate still run).
    Non-numeric → `BillAvenueException` `paidAmount must be a whole number (paise): X`
    → **HTTP 400 before any CU call**. Whole-paise only (docs paisa rule) — decimals
    like `50.50` rejected, gap reported.
  - **Validation gate (fix 3)**: `BillValidationNotSupportedException extends
    BillAvenueException`, gated in `BillValidationService` **before the try** on a
    cached `NOT_SUPPORTED` (case-insensitive); `BillValidationController` rethrows it
    **past the 200-on-error catch** → global handler → **HTTP 400** `message==error`.
    Cache-miss and OPTIONAL pass through (live `ZZZZZZZZZZZZ01` → CU `VE006` 200
    unchanged; real CU failures still 200).
  - **Fetch gate (fix 4)**: `BillFetchNotSupportedException` (same 400 pattern) in
    `BillFetchService` **after `findById`, before `applyDefaults`** — cached
    NOT_SUPPORTED only; **cache-miss never gated** (`VE006` byte-pin intact; live
    `E133` 200). `planDetailsType` `{Id, type}` added JSON-only
    (`@JsonProperty("Id")` + `@JsonAlias("id")` — the raw FAIL_ON_UNKNOWN mapper
    rejected the user's body before this) — **accepted but NOT forwarded to CU**
    (legacy never sent `<planDetails>`; pending user answer).
  - **Live-verified 2026-12-28** (read-only / fail-fast, **zero money**): Flyway
    v7 applied, all four behaviors correct (400/200), fetch pass-through
    `BFR001`/`E133`, legacy :8080 answers 500 on both new routes (additive proof),
    jar MD5 `008F02A84C3AA7AAF96AB1A32B76BFA3`, JVM PID 603913 on :8090.
- ⬜ 7, 9–11 = per BEHAVIOR-MAP §3 order; money/SMS/PID/2FA live tests remain **user-directed only**.

## 7. Cutover plan (unchanged)
Blue-green: new service on alt port → full endpoint matrix vs legacy → nginx flip → old container = rollback. Compose service keeps name `bbps`; jar staging via `docker/app/` (D9).
