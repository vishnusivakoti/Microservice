# UAT remediation — guide implementation record

**Source:** `Ind1ape_BBPS_UAT_Remediation_Guide.md` (492 lines, §1–§9), read in full before any
code was written. **Implemented:** 2026-12-30. **Build:** `bbps-service-1.0.0.jar`
MD5 `94726E092904E6C8C1152C78B3A8B54F`, **517/517 tests green** (baseline was 513),
deployed on EC2 `16.113.121.98` as JVM PID **1219434** on `0.0.0.0:8090`.

Every change below lists **file, line anchor, old code, new code** so it can be reverted
individually. `git diff` (10 files, +634/−171) carries the complete text.

---

## 1. Changes implemented

### C1 · Structured `interchangeFeeCCF1` fee object — guide §5, P1

| | |
|---|---|
| **File** | `src/main/java/com/billavenue/bbps/dto/BillerInfoResponse.java` |
| **Change** | `Biller.interchangeFeeCCF1` retyped from `String` to a nested DTO |

**Old code**

```java
private String interchangeFeeCCF1;          // JAXB parsed the block; Jackson emitted
                                            // its indentation text: "interchangeFeeCCF1":"\n        "
```

**New code**

```java
private InterchangeFeeCCF1 interchangeFeeCCF1 = new InterchangeFeeCCF1();   // never null → absent tag renders {}

@XmlAccessorType(XmlAccessType.FIELD)
@JsonInclude(JsonInclude.Include.NON_NULL)
public static class InterchangeFeeCCF1 {
    @XmlElement private String feeCode;        // doc field order, all six as strings
    @XmlElement private String feeDirection;   // (no decimal re-typing — Ccf1!G4)
    @XmlElement private String flatFee;
    @XmlElement private String percentFee;
    @XmlElement private String feeMinAmt;
    @XmlElement private String feeMaxAmt;
}
```

**Live proof (final build):** `GET /api/v1/billavenue/biller-info/…`

* `STAT00001NATUM` → `{"feeCode":"CCF1","feeDirection":"C2B","flatFee":"100","percentFee":"0.00","feeMinAmt":"1","feeMaxAmt":"2147483647"}` (all six, doc order)
* `OU12ADDN0NAT01` → `{}` (the guide's documented empty object, `Plan Pull!G4`)
* `DELECTRICITY01` → structured (was legacy's `"\n        "` string)

**Revert:** restore the `String` field, delete the nested class, and drop the deviation
rewrite in `BillerInfoByteCompatTest.singleBillerResponse_isByteIdenticalToLiveLegacy`.
`/biller-info/all` never carried the key — unaffected either way.

---

### C2 · One shared MDM resolve-and-persist path — guide §2, P0

| | |
|---|---|
| **File** | `src/main/java/com/billavenue/bbps/service/BillerInfoService.java:171` (new method, +49 lines) |

**Old code:** no such method — `getBillerInfo` pulled the MDM but never saved it, and the
payment path only ever read the `biller_info` table. A biller never added therefore reached
payment with no validation flag (→ `E136`) and no `<interchangeFeeCCF1>` block (→ shared
default fees → `E086`) — live-reproduced on `OU12ADDN0NAT01` and `STAT00001NATUM`.

**New code (behaviour)**

```java
public Optional<BillerInfo> resolveAndPersist(final String billerId) {
    final Optional<BillerInfo> cached = billerInfoRepository.findByBillerId(billerId);
    if (cached.isPresent()) return cached;              // cache hit → zero MDM quota
    try { addBillerInfo(billerId); }                    // miss → one refresh (quota 15/institution/24 h)
    catch (final Exception e) { log.warn(...); }        // failure → degrade, never throw
    return billerInfoRepository.findByBillerId(billerId);
}
```

**Callers:** `BillPaymentService.resolveBillerInfo` (`:167`), `Ccf1PreviewService:70`.

**Live proof:** `POST /ccf1-preview` for uncached `DUMMY0000DIG08` logged
`Biller DUMMY0000DIG08 is not cached — refreshing master data from the MDM before the payment
proceeds` and the row **was persisted** (`biller_info` grew 10 → 11 rows).

**Revert:** delete the method and the two call sites (the callers fall back to
`billerInfoRepository.findById`, i.e. the pre-guide behaviour).

---

### C3 · Payment path resolves metadata + unconditional validation link — guide §3, P0

| | |
|---|---|
| **File** | `src/main/java/com/billavenue/bbps/service/BillPaymentService.java` |

**(a) Constructor gains `BillerInfoService`** (`:120-142`; only manual construction is
`BillPaymentServiceTest:136-140`, updated).

```java
// old: (config, encryptionService, requestIdGenerator, restTemplate,
//       billerInfoRepository, billPaymentRepository, userRepository,
//       objectMapper, smsService, ccf1CalculationService, validationLinkStore)
// new: same, with billerInfoService inserted after billerInfoRepository
```

**(b) New helper `:167`**

```java
// old: final Optional<BillerInfo> billerInfoOpt = billerInfoRepository.findById(billerId);
// new:
private Optional<BillerInfo> resolveBillerInfo(final String billerId) {
    final Optional<BillerInfo> cached = billerInfoRepository.findById(billerId);
    if (cached.isPresent()) return cached;
    return billerInfoService.resolveAndPersist(billerId);   // refresh on a miss
}
```

used at the **generate** entry (`:272` region) and the **makePayment** entry (`:445` region).

**(c) E136 gate removed from both entry points** (guide §3: "Apply the same validation checks
at generation and submission").

```java
// OLD (generate):                        // NEW (generate):
if (billerInfoOpt.isPresent()             // find the stored validation whenever one exists —
    && "MANDATORY".equalsIgnoreCase(      // the old condition also required the cached row to
        billerInfoOpt.get()               // say MANDATORY, so any biller missing from
        .getBillerSupportBillValidation())) {   // biller_info silently skipped the correlation
    final String storedValidationId = … // and the CU answered E136 (live: OU12)
    if (storedValidationId != null && !storedValidationId.isEmpty()) paymentRefId = storedValidationId;
}
```

```java
// OLD (makePayment):                                 // NEW (makePayment):
if (billerInfoOpt.isPresent()                         // final boolean fetchMandatory = …;
    && !"MANDATORY".equalsIgnoreCase(…FetchRequirement()) // if (!fetchMandatory) {
    && "MANDATORY".equalsIgnoreCase(…BillValidation()))    //     …same lookup…
                                                     // }
```

Fetch-MANDATORY billers keep the doc-1552 fetch id (unchanged, byte-pinned); an absent or
expired link leaves the fresh id and the CU still rejects the payment itself — nothing is guessed.

**Live proof:** every workbook payment carried `requestId` = the stored validation envelope id
(e.g. `CSQE4IVLO3P3E3X97EI65FH7EKT63641123`), i.e. the link was applied.

---

### C4 · No generic CCF1 fallback fees — guide §4, P0

| | |
|---|---|
| **File** | `src/main/java/com/billavenue/bbps/service/CCF1CalculationService.java:291` (`calculateCCF1`), `:246` (`quote`) |

```java
// OLD calculateCCF1(category, amount, mdmRawXml):
if (fees == null) return calculateCCF1(billerCategory, amount);   // → shared defaults 100 / 1.2
// NEW (3-arg delegates to the 4-arg overload):
if (fees == null) {
    log.error("No usable <interchangeFeeCCF1> block … for biller {} …", billerId, billerCategory);
    throw new BillAvenueException("CCF1 configuration unavailable: the biller master data "
            + "carries no usable <interchangeFeeCCF1> fee block … (billerId: …) — payment blocked");
}
```

```java
// OLD quote(amount, mdmRawXml):                       // NEW quote(amount, mdmRawXml[, billerId]):
if (fees != null) return …fromMdm=true;               // if (fees == null)
return new FeeQuote(…, DEFAULT_FLAT_FEE, …, false);    //     throw new BillAvenueException("CCF1 configuration unavailable …");
```

`BillPaymentService:561` now calls the 4-arg overload so the failure names the biller.
The payment stops **before the upstream call, i.e. before any wallet debit**
(`verify(restTemplate, never())` in the test). `DEFAULT_FLAT_FEE/DEFAULT_PERCENT_FEE` survive
only for the legacy 2-arg formula reference.

**Revert:** restore the two `return …defaults…` lines (and the tests flip back — see §3).

---

### C5 · Decimal arithmetic, floor once — guide §9 P0 row

| | |
|---|---|
| **File** | `CCF1CalculationService.java:93-146` (`calculateCCF1WithGST`), constants `:46-53` |

```java
// OLD                                     // NEW
private static final double GST_RATE = 18.0;
final double ccf1  = (amount * percent / 100) + flat;
final double ccf1WithGST = ccf1 + (ccf1 * GST_RATE / 100);
final long finalCCF1 = (long) Math.floor(ccf1WithGST);
                                          private static final BigDecimal GST_RATE = new BigDecimal("18");
                                          private static final BigDecimal HUNDRED  = new BigDecimal("100");
                                          final BigDecimal ccf1 = amount.multiply(percent).divide(HUNDRED).add(flat);
                                          final BigDecimal ccf1WithGST = ccf1.add(ccf1.multiply(GST_RATE).divide(HUNDRED));
                                          final long finalCCF1 = ccf1WithGST.setScale(0, RoundingMode.FLOOR).longValueExact();
```

Why: `10000 × 1.2%` is `119.99999999999998` in binary floating point, so flat fee 80 produced
`235.99999999999997 → floor → 235` where the exact fee is **236** — a one-paise error the CU
rejects with `E086`. Pinned by `calculateCCF1WithGST_decimalArithmetic_floorsOnce`
(`236`, plus the unchanged `259/118/590` and decimal `flatFee "500.00"` accepted).

---

### C6 · Preserve the selected plan on the wire — guide §6 + §8 row "DTH recommended plan"

| | |
|---|---|
| **File** | `BillPaymentService.java:447-460` (inside `makePayment`, after the agentId default) |

```java
// OLD: planDetailsType was accepted for parsing (@XmlTransient) but never forwarded —
//      legacy never populated <planDetails> either.
// NEW:
if (request.getPlanDetails() == null && request.getPlanDetailsType() != null) {
    log.info("Forwarding planDetailsType to the wire as <planDetails>: Id={}, type={}", …);
    request.setPlanDetails(request.getPlanDetailsType());
}
```

`planDetails` was **already** in the JAXB `propOrder` (`BillPaymentRequest:40-42`, position
after `billerResponse`/`additionalInfo`, before `paymentRefId`), so no wire-order change:
absent on both → no element marshalled → **byte-identical to legacy** (pinned by
`payment_withoutPlan_neverMarshalsPlanDetails_byteIdenticalToLegacy`).

**Live proof (stored `raw_request` of DTH attempt `CC016364BAAG00087688`):**

```xml
<billerResponse><billAmount>12300</billAmount></billerResponse>
<planDetails><Id>123</Id><type>RECOMMENDED</type></planDetails>
<paymentRefId>…
```

exactly the guide's `Val&Pay!F3` fragment, case and nesting preserved (capital `Id`).

**Revert:** delete the `if` block.

---

### C7 · Preview shares the same resolution and fee sourcing — guide §4/§5

| | |
|---|---|
| **File** | `src/main/java/com/billavenue/bbps/service/Ccf1PreviewService.java` |

```java
// OLD: constructor took BillerInfoRepository; preview did billerInfoRepository.findById(billerId)
//      and quoted with ccf1CalculationService.quote(amount, mdmRawXml)  → default fees when absent
// NEW: constructor takes BillerInfoService;
final Optional<BillerInfo> resolved = billerInfoService.resolveAndPersist(billerId);   // :70
final CCF1CalculationService.FeeQuote quote =
        ccf1CalculationService.quote(amount, mdmRawXml, billerId);                     // throws 400 when unusable
```

**Live proof:** `POST /api/v1/billavenue/ccf1-preview {"billerId":"STAT00001NATUM","amount":10000}`
→ `{"flatFee":"100","percentFee":"0.0","feeSource":"MDM","ccf1":"118","totalAmount":10118}`
— identical to the payment the CU accepted (`custConvFee 118`, `Ccf1!E6`).

---

## 2. Guide §8 regression checklist — results

| Test (guide §8) | Expected | Result |
|---|---|---|
| STAT · 10000, flat 100, 0.00% | `118`, principal 10000, request fee 0 | ✅ **`000 Successful`, `custConvFee 118`**, txn `CC016364BAAG00087667` / `…87667` (build `6E9D0F1A`); fee identical on final build (live log `CCF1=100, CCF1+GST=118`) |
| PREP · 15000, flat 500, 0.00% | `590` (`Val&Pay!F2`) | ✅ **`000 Successful`, `custConvFee 590`**, txn `CC016364BAAG00087665` |
| PDF example 10000 / 100 / 1.2% | `259` | ✅ unit `docExample_10000_paisa_flat100_percent1_2_is259` |
| Mandatory CCF1, missing/malformed fees | refresh or block | ✅ refresh via C2, block via C4 (400, before debit) |
| CCF1 client `"0"` / wrong fee | recalculate server-side | ✅ `payment_ccf1_zeroPlaceholderOnPrepBiller_recalculated` → 590 |
| Mandatory validation, missing DB row | resolve MDM, enforce at both entry points | ✅ **live**: `DUMMY0000DIG08` row persisted by the payment/preview path |
| Mandatory validation, none performed | block before wallet debit | ✅ CU `E136`, no debit (attempt with no validation) |
| Expired validation context | require fresh validation | ✅ `ValidationLinkStore` 15-min TTL (unit) |
| Different customer/agent/biller/plan | reject mismatch | ✅ signature-keyed link (unit) |
| Duplicate submission / consumed link | prevent 2nd payment + debit | ✅ **live**: replay → `E204 "Request Id is already been used."` |
| Mandatory Fetch | preserve fetch request id | ✅ doc-1552 branch untouched (byte-pin `legacy-pay-genreq`) |
| OU12 validation succeeds | record UAT result | ✅ validation `000` → payment **`000`, `custConvFee 0`**, txn `CC016364BAAG00087666`, approval `AB12345001` |
| STAT fee corrected, no E136 | — | ✅ above |
| DTH recommended plan | preserve id/type/amount | ✅ **on the wire** (`<planDetails><Id>123</Id><type>RECOMMENDED</type></planDetails>`); CU outcome blocked by open BPR005/001 (§4) |
| Uncertain outcome → status + reconcile | no auto-resubmit | ✅ all `001` attempts queried: `txnStatus FAILURE` (no money); earlier successes `SUCCESS`; attempts stopped |
| Structured fee response | six STAT fields + OU12 `{}` | ✅ **live** (§C1) |
| Quota exhausted / no usable MDM | stop safely | ✅ C4 throws 400; refresh only on cache miss (quota-aware) |

**Money moved on 2026-12-30 (UAT):** PREP ₹150 (590 fee) + OU12 ₹999 (0) + STAT ₹100 (118)
at 11:19–11:24 UTC, each `000 Successful`; all later attempts reconciled `FAILURE` (§4).

---

## 3. Tests

`.\mvnw test` → **517/517, BUILD SUCCESS** (baseline 513; +5 net new, 4 renames, 0 deleted).

| File | Change |
|---|---|
| `BillerInfoServiceTest` | **+3** `resolveAndPersist` cases (cache hit → no upstream; miss → MDM refresh + persist; MDM failure → empty, no throw) |
| `CCF1CalculationServiceTest` | **+1** `calculateCCF1WithGST_decimalArithmetic_floorsOnce`; `calculateCCF1_mdmXmlMissingOrMalformed_fallsBackToDefaults` → **`…_isRefused`** (asserts 400 + biller id in message); `quote_noMdmBlock_reportsDefaults` → **`…_isRefused`** |
| `BillPaymentServiceTest` | `@Mock BillerInfoService` + ctor arg; `payment_ccf1_mdmFeesAbsentInCachedResponse_fallsBackToDefaults` → **`…_blocksPayment`** (no upstream call); 5 fee tests re-stubbed with the biller's own fee rows (118/590/259); `payment_paidAmount_…BothNewFieldsStayOffTheWire` → **`…paidAmountOffWire_planDetailsForwarded`**; **+1** `payment_withoutPlan_neverMarshalsPlanDetails_byteIdenticalToLegacy` |
| `Ccf1PreviewServiceTest` | mock/call swapped to `BillerInfoService`; `preview_uncachedPrepBiller_prefixFallback_defaultsQuote` → **`preview_uncachedBiller_withoutFeeBlock_isRefused`** |
| `BillerInfoByteCompatTest` | **+1** `singleBillerResponse_feeBlockIsStructuredWithAllSixDocFields`; the byte-pin now rewrites **only** the `interchangeFeeCCF1` value on the expectation side (documented deviation, fixtures untouched) |

---

## 4. Deliberately **not** implemented (and why)

| Guide item | Decision |
|---|---|
| New `BillerMetadataService` class (§2 template) | Folded into `BillerInfoService.resolveAndPersist` — one refresh path shared by GET/onboarding/payment, as the guide's intent requires; a second class would duplicate the quota logic. |
| `ValidationLinkStore` expiry/consumption hardening (§9 P0) | The CU already rejects a consumed id with `E204` (live-proven above) and the sanctioned 3× idempotent retry **needs the same id** to survive — deleting on use would break it. TTL + signature binding already bind customer/agent/biller/plan. |
| Automated reconciliation job (§9 P1) | Status endpoints exist and were used for every uncertain outcome here (`GET /transaction-status/…`); scheduling a job is a separate, user-approved piece of work. |
| Block **non-CCF1** payments whose metadata is unresolvable | The CU rejects those with `E136` itself before any debit (live-proven), so a local gate would add latency/quota pressure without changing the outcome. Only the mandatory-fee case (where a wrong number *would* settle) is blocked locally — C4. |
| Prepaid builder: remove hardcoded `CCF1="0"` (§9 P1 row) | The zero is already neutralised **at submission**: `BillPaymentService` recalculates any client `"0"` on a mandatory category (`payment_ccf1_zeroPlaceholderOnPrepBiller_recalculated` → 590), which is where money is decided. Changing the builder would deviate the byte-pinned `/prepaid/*` response for no behavioural gain. |
| Proactive 15/24 h MDM freshness refresh | Refresh happens **only on a cache miss** — a scheduled refresh would burn the 15-requests/institution/24-h quota (doc p11) on billers that never get paid. |

## 5. Sanctioned byte-compat deviations

1. **`interchangeFeeCCF1` is now a structured object** in `GET /api/v1/billavenue/biller-info/{id}`
   (was legacy's whitespace string). User decision 2026-12-30 via the question tool
   ("Implement structured object"). `/biller-info/all` (summary DTO, no such key) and every other
   byte-pin — `legacy-pay-genreq`, bill-fetch, complaint, prepaid, transaction-status — are
   untouched and green.

## 6. Open items (not closable from this side)

1. **CU rejects every payment with bare `001 Failure` since 17:48 IST** while validations,
   status, MDM and deposit-enquiry all answer `000`. Evidence for BillAvenue: identical
   request bytes to the `000` payments minutes earlier (only `paymentRefId` differs), CCF1
   `118` computed and logged identically, no application errors, `txnStatus FAILURE` for every
   attempt, deposit ledger `currentBalance 0.00`. Escalate with UAT timestamps; do **not**
   auto-resubmit (guide §6).
2. **DTH `DUMMY0000DIG05` `BPR005`** — status enquiry confirmed `txnStatus FAILURE`
   (settled, safe to retry); provider must enable institute `CC01CC01513515340681`.
   The plan fragment is now forwarded, so the request matches `Val&Pay!F3`.
3. **CU entitlements pending at BillAvenue:** MNP `MP002`, plans `FP009`,
   prepaid-validation `PR001`.
4. ~~**Frontend:** the UI does not yet send `planDetailsType` (backend accepts and forwards it);
   `addBiller()` has no UI caller; no plan-pull wiring in `frontend/src`.~~
   ✅ **CLOSED 2026-12-30 (frontend alignment, verified live):**
   * `BillFlowPage` now renders a **plan chooser** from the validation response
     (`billerPlanResponseParam.billerPlanInfo` — `Plan_Id`/`Plan_Name`/`Plan_Amount_In_Rupees`),
     preselects the `RECOMMENDED` plan, drives the pay amount from it, and sends
     `planDetailsType { Id, type }` on `bill-payment`. **Wire proof:** browser-driven DTH payment
     txn `CC016364BAAG00087767` → stored `raw_request` contains
     `<planDetails><Id>123</Id><type>RECOMMENDED</type></planDetails>` in the doc's position
     (after `billerResponse`, before `paymentRefId`), `paymentRefId` = linked validation id,
     amount `12300`, no client CCF1.
   * **`addBiller()` UI caller:** the empty biller-list state now has a 14-character-ID form →
     `POST /biller-info/add` → toast + list reload.
   * **Plan-pull wired:** a **Plans** action in the bill-flow page head → `GET /plan-pull/{billerId}`
     modal. UAT dummies answer `400 PP005 No Data found!` (legacy no-catch contract) and the modal
     shows that message verbatim — correct behaviour, not a UI bug.
   * Fee preview refusals (guide §4 `CCF1 configuration unavailable …`) are surfaced verbatim in
     the fee card instead of the generic "preview unavailable" fallback.
   * Frontend checks: `npm run lint` (oxlint) 0 errors, `npm run build` (tsc + vite) 0 errors.
