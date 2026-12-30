# BEHAVIOR-MAP — legacy `BBPS_UPDATED` → rewrite acceptance checklist

> **Source of truth:** read-only walk of `C:\Users\hp\OneDrive\Desktop\BBPS\BBPS_UPDATED\BBPS-BACKEND`
> (Spring Boot 3.2.0, package `com.OneIndiaPay`), 2026-12-26.
> Every route the frontend (`BBPS_Frontend`) can hit must behave **byte-compatible**
> after the rewrite: same path, method, envelope, JWT scheme, status codes.
> Fix-by-design exceptions (already approved in `services\bbps\README.md`) are marked 🔧.
>
> Inventory summary: **39 active endpoints / 14 live controllers** (15 files —
> `BillPaymentController.java` is 100% commented out; its services are live beans).
> **+2 additive routes since the walk** (slice 6c: `GET /biller-categories`,
> `GET /biller-info/full`) → 41 routes in the rewrite; the original 39 stay
> byte-compatible.

## Legend
- ✅ = in rewrite scope, slice order below
- ⛔ = deliberately NOT carried over (with reason)
- ⚠️ = legacy quirk that must be replicated or deliberately fixed (🔧)

---

## 0. Global facts (apply to every route)

| Fact | Legacy behavior | Rewrite rule |
|---|---|---|
| Auth enforcement | **None** — `SecurityConfig` `.anyRequest().permitAll()` (SecurityConfig.java:34-36); JWT filter runs but never rejects | ✅ keep permitAll for byte-compat (hardening = later phase, not this rewrite) |
| JWT scheme | Header `Authorization: Bearer <token>`, HS256, raw `secret.getBytes()`, claims `userId` + subject=email, expiry `jwt.expiration` (JwtService.java:18-41) | identical algorithm/claims so **existing tokens keep validating** |
| CORS | `*` origins/headers, GET/POST/PUT/DELETE/OPTIONS, no credentials (CorsConfig.java:17-24) | identical |
| Envelope | `ApiResponse{success:boolean, message, data, error}` (dto/ApiResponse.java:11-16) | byte-identical JSON field names/order-insensitive |
| Validation errors | `@Valid` body failures + malformed JSON → **HTTP 500** (no handler; catch-all wins) | 🔧 → **400** with `ApiResponse.error` (approved blueprint) |
| Path/method validation (`ConstraintViolationException`) | 400 `Validation failed: …` (GlobalExceptionHandler.java:27) | keep 400 |
| Upstream 4xx/5xx | `HttpClientErrorException` → passthrough status; `HttpServerErrorException` → 500 (handlers :35,:43) | keep |
| Catch-all | 500 + `ApiResponse.error("An unexpected error occurred: " + msg)` — **message leak** | 🔧 → generic message + log detail (approved) |
| Timeouts | shared RestTemplate 60 s connect / 120 s read (RestTemplateConfig.java:18-19) | 🔧 → BillAvenue calls **300 s** per spec (edge 310 s) |
| Sessions | STATELESS, CSRF off | keep |
| Actuator | `health,info` exposed, `show-details=always` | keep (watchdog probes `/actuator/health`) |

---

## 1. Route checklist (39)

### Auth (slice 1) — AuthController `/api/v1/auth` (AuthController.java)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 1 | `/api/v1/auth/register` | POST | `RegisterRequest` @Valid | `ApiResponse<LoginResponse>` | ✅ slice 1 |
| 2 | `/api/v1/auth/login` | POST | `LoginRequest` @Valid | `ApiResponse<LoginResponse>` | ✅ slice 1 |

### Users — UserController `/api/v1/users`
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 3 | `/api/v1/users/{userId}` | GET | — | `ApiResponse<User>` (**entity leaked**) | ✅ slice 1b (same DB, trivial) |
| 4 | `/api/v1/users/{userId}` | PUT | `UpdateUserRequest` @Valid | `ApiResponse<User>` (entity leaked) | ✅ slice 1b — entity field set must match (frontend may read it) |

### Biller Info / MDM — BillerInfoController `/api/v1/billavenue` (slice 2)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 5 | `/api/v1/billavenue/health` | GET | — | `ApiResponse<String>` | ✅ slice 0 (trivial, ships with scaffold) |
| 6 | `/api/v1/billavenue/biller-info/{billerId}` | GET | path var @Size(14) | `ApiResponse<BillerInfoResponse>` | ✅ slice 2 |
| 7 | `/api/v1/billavenue/biller-info/all` | GET | — | `ApiResponse<List<BillerSummary>>` | ✅ slice 2 |
| 8 | `/api/v1/billavenue/biller-info/add` | POST | nested `AddBillerRequest` | `ApiResponse<BillerSummary>` | ✅ slice 2 |
| 9 | `/api/v1/billavenue/biller-info/{billerId}` | DELETE | — | `ApiResponse<String>` | ✅ slice 2 |
| 10 | `/api/v1/billavenue/biller-info/delete-all` | DELETE | — | `ApiResponse<String>` ⚠️ unauth mass-delete | ✅ keep (compat) — 🔧 flag for later hardening |
| 11 | `/api/v1/billavenue/test/biller-info` | GET | — | `ApiResponse<BillerInfoResponse>` ⚠️ hardcoded billerId | ✅ keep (compat; harmless read) |
| 11b | `/api/v1/billavenue/biller-categories` | GET | — | `ApiResponse<List<BillerCategoryResponse>>` — **NEW, not in legacy** (additive): the 28 frontend categories (Flyway V7 `biller_categories`, sort order) so PayBills stops hardcoding them | ✅ slice 6c |
| 11c | `/api/v1/billavenue/biller-info/full` | GET | — | `ApiResponse<List<BillerDetail>>` — **NEW, not in legacy** (additive): same list as #7 **plus** the four MDM flags (`billerAdhoc`, `billerPaymentExactness`, `billerFetchRequiremet`, `billerSupportBillValidation`) + `inputParams`; #7 `/all` stays byte-pinned | ✅ slice 6c |

### Bill Fetch — BillFetchController `/api/v1/billavenue` (slice 3)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 12 | `/api/v1/billavenue/bill-fetch` | POST | `BillFetchRequest` | `ApiResponse<BillFetchResponse>` | ✅ slice 3; **+ NOT_SUPPORTED gate** slice 6c: cached biller with `biller_fetch_requirement = NOT_SUPPORTED` → **HTTP 400** `BillFetchNotSupportedException` (message==error) *before* any CU call; **cache-miss never gated** (VE006 byte-pin intact) |
| 13 | `/api/v1/billavenue/test/bill-fetch/{billerId}/{customerId}` | GET | — | `ApiResponse<BillFetchResponse>` | ✅ keep route; 🔧 literals → config (landed slice 3) |

### Transaction Status — TransactionStatusController `/api/v1/billavenue` (slice 4)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 14 | `/api/v1/billavenue/transaction-status` | POST | `TransactionStatusRequest` | `ApiResponse<TransactionStatusResponse>` | ✅ slice 4 |
| 15 | `/api/v1/billavenue/transaction-status/{trackType}/{trackValue}` | GET | — | `ApiResponse<TransactionStatusResponse>` | ✅ slice 4 (GET triggers upstream POST) |

### Complaints — ComplaintController `/api/v1/billavenue/complaints` (slice 5)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 16 | `…/complaints/register` | POST | `ComplaintRegistrationRequest` | `ApiResponse<ComplaintRegistrationResponse>`; ⚠️ errors → **HTTP 200** + `ApiResponse.error` (ComplaintController.java:30) | ✅ slice 5 — **keep 200-on-error** (frontend depends on it) |
| 17 | `…/complaints/track` | POST | `ComplaintTrackingRequest` | same 200-on-error pattern (:43) | ✅ slice 5 |
| 18 | `…/complaints/track/{complaintId}` | GET | — | 200-on-error (:59) | ✅ slice 5 |
| 18b | `…/complaints/dispositions` | GET | — | `ApiResponse<List<ComplaintDispositionResponse>>` — **NEW, not in legacy** (additive): serves the doc 3016–3043 disposition list (V6 `complaint_dispositions`) so the frontend stops hardcoding it; register/track are **not** validated against it (CU enforces) | ✅ slice 5b |

### Bill Validation — BillValidationController `/api/v1/billavenue` (slice 6)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 19 | `/api/v1/billavenue/bill-validation` | POST | `BillValidationRequest` | `ApiResponse<BillValidationResponse>`; ⚠️ 200-on-error (:35) | ✅ slice 6; **+ NOT_SUPPORTED gate** slice 6c: cached `biller_support_bill_validation = NOT_SUPPORTED` → **HTTP 400** (custom exception rethrown **past** the 200-on-error catch — user decision 2026-12-27); cache-miss/OPTIONAL + real CU failures keep 200-on-error |

### Plan Pull — PlanPullController `/api/v1/billavenue` (slice 6)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 20 | `/api/v1/billavenue/plan-pull` | POST | `PlanPullRequest` | `ApiResponse<PlanPullResponse>` | ✅ slice 6 |
| 21 | `/api/v1/billavenue/plan-pull/{billerId}` | GET | — | `ApiResponse<PlanPullResponse>` | ✅ slice 6 |
| 21b | `/api/v1/billavenue/deposit-enquiry` | POST | `DepositEnquiryRequest` | `ApiResponse<DepositEnquiryResponse>` — **NEW, not in legacy** (additive; doc 3766–3926 is the sole reference, zero legacy code); ⚠️ failures → **HTTP 400** + `message==error` (no try/catch → global handler — user decision 2026-12-27, standard contract NOT 200-on-error); `/billpay/` family wire (form, ver=1.0, no query, direct decrypt); CU enforces DR/CR + date formats | ✅ slice 6b |

### Prepaid — PrepaidController `/api/v1/billavenue/prepaid` (slice 7)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 22 | `…/prepaid/mnp` | POST | `MnpRequest` | `ApiResponse<MnpResponse>`; ⚠️ 200-on-error (:37) | ✅ slice 7 |
| 23 | `…/prepaid/plans` | POST | `RechargePlanRequest` | ⚠️ 200-on-error (:51) | ✅ slice 7 |
| 24 | `…/prepaid/validate` | POST | `PrepaidRechargeValidationRequest` | ⚠️ 200-on-error (:66) | ✅ slice 7 |
| 25 | `…/prepaid/payment-request` | POST | `PrepaidPaymentRequest` | `ApiResponse<BillPaymentRequest>`; ⚠️ 200-on-error (:81) | ✅ slice 7 |

### Bill Payment (money) — NewBillPaymentController `/api/v2/billavenue` (slice 8 — live tests **user-directed only**)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 26 | `/api/v2/billavenue/bill-payment` | POST | `BillPaymentRequest` | `ApiResponse<BillPaymentResponse>` | ✅ slice 8; **+CCF1 auto-calc** slice 6b (doc 3563–3727): no client `amountInfo.CCF1` + billerId `STAT*`/`*PREP*`/`NATI*` → fee auto-filled `(amount*1.2/100)+100` +18% GST **floored**; client-provided CCF1 always wins; legacy live path never calculated (dead-code gap closed per user decision 2026-12-27); **+`paidAmount`** slice 6c: JSON-only (`@XmlTransient`, NON_NULL) — overrides `amountInfo.amount`, creates the block when missing; non-numeric → **HTTP 400 pre-CU** `paidAmount must be a whole number (paise): X` (whole paise only — decimals rejected, gap reported); **+`planDetailsType`** slice 6c: JSON-only `{Id,type}` (`@JsonProperty("Id")`+`@JsonAlias("id")`) — **accepted but NOT forwarded to CU** (legacy never sent `<planDetails>`; pending user answer) |
| 27 | `/api/v2/billavenue/generate-payment-request` | POST | `GeneratePaymentRequest` | `ApiResponse<BillPaymentRequest>` | ✅ slice 8; **+`paidAmount`** slice 6c: JSON-only — overrides the selected amount option + clears `amountTags`; non-numeric → **HTTP 400 pre-CU** (same message as #26) |
| 28 | `/api/v2/billavenue/transactions` | GET | — | `ApiResponse<List<TransactionDTO>>`; ⚠️ explicit 401 (:57), 404 unknown user (:65) | ✅ slice 8 |

### Transactions (own DB) — TransactionController `/api/v1/transactions` (slice 9)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 29 | `/api/v1/transactions/history` | GET | — | `ApiResponse<List<Transaction>>` (entity); anon → **empty list 200** (:29) | ✅ slice 9 |
| 30 | `/api/v1/transactions/category/{category}` | GET | — | same; anon → **NPE→500** (:46) ⚠️ inconsistent with #29 | ✅ keep quirk? 🔧 decide: replicate 500 vs unify — **replicate** (compat first) |
| 31 | `/api/v1/transactions/search/txn-ref/{txnRefId}` | GET | — | `ApiResponse<List<Transaction>>` | ✅ slice 9 |
| 32 | `/api/v1/transactions/search/request-id/{requestId}` | GET | — | `ApiResponse<List<Transaction>>` | ✅ slice 9 |

### Mobile/OTP — MobileTransactionController `/api/v1/mobile` (slice 10 — SMS = **user-directed only**)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 33 | `/api/v1/mobile/transactions/{mobileNumber}` | GET | — | **raw `List<BillPayment>`** (no envelope); error → 500 empty body | ✅ slice 10 — ⚠️ unauth PII lookup; keep for compat, 🔧 flag. **Discovered 2026-12-29:** rows with `inputParams` hit an unbreakable Jackson cycle (`inputParams[].billPayment` back-ref) → recurses until stack blow → mid-write failure → **200 + partial nested JSON + appended catch-all envelope** (unparseable body). Legacy = identical mechanism (same entities/mapper); exact truncation depth is JVM-stack-dependent in both — pinned in `MobileTransactionControllerTest`. Frontend errors out for params-bearing rows in both stacks. |
| 34 | `/api/v1/mobile/send-otp` | POST | `Map{mobileNumber}` | `Map{success,message}` (no envelope) | ✅ slice 10 (live SMS user-directed) |
| 35 | `/api/v1/mobile/verify-otp` | POST | `Map{mobileNumber,otp}` | `Map{success,message}` | ✅ slice 10 — **OTP never stored in DB** (standing rule) |

### Legacy raw controller — BillAvenueController `/api/billavenue` (slice 11)
| # | Route | Method | Req | Resp | Status |
|---|---|---|---|---|---|
| 36 | `/api/billavenue/biller-info/{billerId}` | GET | — | **raw String** (decrypted XML) | ✅ slice 11 |
| 37 | `/api/billavenue/bill-payment` | POST | `BillPaymentRequest` | **raw BillPaymentResponse** (no envelope) | ✅ slice 11 (money → user-directed) |
| 38 | `/api/billavenue/transaction-status/{txnRefId}` | GET | — | **raw String** | ✅ slice 11 |

### Debug — DecryptionDebugController `/api/debug` ⛔
| # | Route | Why excluded |
|---|---|---|
| — | `GET /api/debug/config-info` | ⛔ **leaks first 8 chars of working-key + IV** (DecryptionDebugController.java:37-40). Not in frontend surface (Phase-0 matrix never touched it). |
| — | `GET /api/debug/test-all-decreptions` | ⛔ decrypt test harness |
| — | `POST /api/debug/test-custom-encrypted` | ⛔ free decryption oracle |
> ⛔ decision: **dropped entirely** (approved blueprint: "remove /api/debug"). If any
> unknown caller appears in nginx logs post-cutover we revisit.

### Dead code ⛔
- `BillPaymentController` (`/api/v1/billavenue`) — fully commented out, 0 routes. Not reproduced; its *services* (BillPaymentService, SimplePrepaidRechargeService, PrepaidRechargeJsonService, CCF1CalculationService) are live beans feeding other controllers → their logic moves into the new modules.

---

## 2. Cross-cutting compat contract

1. **Envelope**: `{"success":bool,"message":str,"data":any,"error":str}` on every enveloped route; routes 33–35, 36–38 stay raw (byte-compat).
2. **JWT**: same secret/expiry config keys (now env-sourced), HS256, claims `userId`+email-subject → **existing frontend sessions survive**.
3. **Status codes**: keep every legacy status incl. 200-on-error (16–18, 19, 22–25) and the #30 anon→500; 🔧 only the two approved fixes: body-validation 500→400, catch-all message leak.
4. **Entity-leak routes** (3, 4, 29–32): response JSON must keep the legacy `User`/`Transaction` field names — DTOs will mirror entity serialization (check during slice implementation).
5. **GETs that trigger upstream/writes** (15, 21, 13, 6): preserved as-is.
6. **Config**: secrets env-only (`docker/.env`), `billavenue.*` keys keep names for familiarity; `ddl-auto` replaced by **Flyway baseline on existing `bbpsdb`**.
7. **Test-data endpoints** (11, 13): keep route, move literals to config.

## 3. Slice order (one at a time: implement → test → verify → next)

| Slice | Routes | Risk |
|---|---|---|
| 0 — scaffold + `GET /api/v1/billavenue/health` | 5 | none (own-end) |
| 1 — auth + users | 1–4 | own-end (DB read/write on existing users table) |
| 2 — biller info/MDM | 6–11 | safe upstream read |
| 3 — bill fetch | 12–13 | safe upstream read |
| 4 — transaction status | 14–15 | safe upstream read |
| 5 — complaints | 16–18 | upstream write (complaint, no money) |
| 6 — validation + plan pull | 19–21 | safe upstream read |
| 7 — prepaid | 22–25 | upstream write (recharge = money → live tests user-directed) |
| 8 — bill payment v2 | 26–28 | 💰 money → user-directed |
| 9 — transaction history (own DB) | 29–32 | own-end |
| 10 — mobile/OTP | 33–35 | SMS → user-directed |
| 11 — legacy raw controller | 36–38 | 💰 money → user-directed |
| ⛔ debug + dead controller | — | dropped |

**Test policy (every slice):** unit tests for service/crypto/validation logic + MockMvc
tests per route (happy path envelope byte-check, validation→400 🔧, legacy-quirk status
codes, JWT pass-through behavior) — written **with** the code, `mvnw test` green before
the slice is called done. Sonar + springdoc (Swagger) = final phase, code kept
annotation-ready from slice 0.
