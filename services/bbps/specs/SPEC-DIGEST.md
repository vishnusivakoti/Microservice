# SPEC-DIGEST — BillAvenue BBPS v2.8.5 + Prepaid Recharge v2.4.1

> **Status:** both PDFs read in full (2026-12-26). This digest is the single
> working reference for the `services\bbps\` rewrite. When digest and PDF ever
> disagree, **the PDF wins** — re-read the cited page and fix this file.
>
> Sources (extracted text with `--- page N ---` markers):
> - `BBPS-v2.8.5.txt` (80 pages, 4,006 lines) ← `Bharat Bill Payment System_Version_2.8.5.pdf`
> - `Prepaid-Recharge-v2.4.1.txt` (45 pages, 1,684 lines) ← `BillAvenue_Prepaid_Recharge_API_V2.4.1.pdf`
>
> Staging base (both docs): `https://stgapi.billavenue.com/billpay`

---

## 1. Transport & envelope (both specs)

| Item | Rule | Source |
|---|---|---|
| Method/transport | POST over HTTPS, **TLS 1.2 only** | BBPS p6 |
| POST parameters (query/body, both docs identical) | `accessCode`, `requestId`, `encRequest`, `ver`, `instituteId` | BBPS p7, Prepaid p9 |
| `accessCode` | 18-digit alphanumeric, per-AI, every request | Prepaid p20 |
| `requestId` | **exactly 35** alnum chars, unique. Format = 27 random chars + `YDDDhhmm` (Y = last digit of current year, DDD = day-of-year, hh = 24h, mm = minutes) | BBPS p7, Prepaid p9 |
| `ver` | **1.0** for everything **except Complaint register/track = 2.0** (NPCI gave new complaint APIs) | BBPS p51, p54 |
| `instituteId` | provided by BillAvenue at onboarding | BBPS p7 |
| Encryption | **AES-128, CBC, PKCS5Padding**; IV confidential, shared separately; working key per-AI. Encrypt the sample XML → send as `encRequest`; decrypt response with same key | BBPS p6–7, Prepaid p9 |
| Body format | Encrypted data in request body only, no param name in header (MDM note, BBPS p11) | |
| Amounts | **paise everywhere** — except Plan API returns INR (convert → paise before payment) and Prepaid Validation `rechargeAmount` is in rupees | BBPS p7, Prepaid p22, p26 |
| Timeout | **300 s ±15 s** per API (edge.conf 310 s already compliant) | BBPS p6, Prepaid p7 |
| Awaited txns | AI holds customer funds; raise Transaction Status **after 15 min** | BBPS p17, Prepaid p11 |
| Success semantics | `responseCode "000"` = call OK — **for payments confirm via `txnStatus` in Transaction Status API, not the payment response alone** | BBPS p48 |
| `txnRespType` | `FORWARD TYPE RESPONSE` = treated successful; reversal type = amount refunded | BBPS p32 |
| Payment modes | NEFT & IMPS **inactive** (NPCI). Payment mode must **exactly** match customer's selection — pass nothing else | BBPS p9–10, Prepaid p8 |

### `agentDeviceInfo` rules (fetch + payment, both specs)
- Values **must be dynamic, never static** (BBPS p24 explicit note).
- `initChannel` ∈ [MOB, INT, AGT, INTB, MOBB, POS, ATM, BNKBRNCH, BSC, KIOSK, MPOS]; must be a channel enabled for the biller.
- MOB/MOBB → `ip`, `imei`, `os`, `app` mandatory. INT/INTB → `ip` + `mac` mandatory (`mac` format `A1-B2-C3-D4-E5-F6`). IP: basic regex, 7–15 chars.

### Common validation anchors
- `agentId`: **20** chars alnum, may contain `_@./#&+-`, prefix must match AI's COU-assigned unique id.
- `billerId`: **exactly 14** alnum.
- `customerMobile`: **10** digits, must start with **6, 7, 8 or 9**.
- `customerPan`: 10 chars (5 upper alpha + 4 digits + 1 alpha).
- `customerAdhaar`: 12 chars.

---

## 2. BBPS v2.8.5 — endpoint contracts

### 2.1 Biller Info / MDM — `extMdmCntrl/mdmRequestNew/{xml,json}`
- Req: `<billerInfoRequest><billerId>` (14 chars; list **1–2000** ids) / JSON `{"billerId":[...]}`.
- **Must be called before any Fetch/Payment/Validation** to get current params (BBPS p11).
- **Rate limit: 15 MDM calls per AI per 24 h** (BBPS p11) → cache in DB, incremental refresh by billerId (spec recommends caching, p11).
- Resp `<billerInfoResponse>`: `responseCode`, `biller[]` with — `billerId, billerAliasName, billerName, billerCategory, billerAdhoc, billerCoverage, billerFetchRequiremet (MANDATORY|OPTIONAL|NOT_SUPPORTED), billerPaymentExactness (Exact|Exact and above|Exact and below), billerSupportBillValidation (MANDATORY|OPTIONAL|NOT_SUPPORTED), supportPendingStatus, supportDeemed, billerStatus (ACTIVE|FLUCTUATING), billerTimeout, billerInputParams[].paramInfo{paramName,dataType(NUMERIC|ALPHANUMERIC),isOptional,minLength,maxLength,regEx,visibility,values}, billerAmountOptions, billerPaymentModes (structured paymentModeInfo list w/ min/max), billerDescription, rechargeAmountInValidationRequest, billerPaymentChannels (paymentChannelInfo list w/ min/max), billerAdditionalInfo, billerAdditionalInfoPayment, planAdditionalInfo, planMdmRequirement, billerResponseType (SINGLE), billerPlanResponseParams, interchangeFeeCCF1, errorInfo[]`.
- JSON quirks: `billerInputParams[].paramsList[]`, `billerPaymentModes.paymentModeList[]`, `billerPaymentChannels.paymentChannelList[]` (nested one level deeper than XML); booleans/numbers arrive as strings.

### 2.2 Bill Fetch — `extBillCntrl/billFetchRequest/{xml,json}`
- Req `<billFetchRequest>`: `agentDeviceInfo`, `agentId`, `billerId`, `customerInfo` (mobile mandatory), `inputParams.input[]{paramName,paramValue}` — params must match MDM config.
- Remitter info rules live here (BBPS p22–23):
  - `PaymentRefId` mandatory for **all** txns regardless of amount/category.
  - **> ₹50,000** (any mode, all categories incl. CCBP): Remitter Name + PaymentRefId + Payment Account Info + payment mode mandatory. CCBP "mandatory regardless of amount" rule is **NULL and VOID**.
  - Payment Account Info: pipe (`|`) separated if multiple values; VPA must contain `@`.
  - **> ₹50,000 + CASH → PAN mandatory.**
  - Credit Card / Loan Repayment category: Credit Card, Wallet, Prepaid Card modes **disabled**.
  - Channels INT/MOB/AGT: Internet Banking, NEFT, IMPS **disabled**.
  - Payment-mode → Payment Account Info formats: Internet Banking `IFSC|AccountNo` or `txnRefId|txnRefId`; CC/DC `last4|issuer` / tokenized|issuer / `txnRefId|txnRefId`; Prepaid `CardNum|AuthCode`; IMPS `MMID|MobileNo`; NEFT `IFSC|AccountNo`; UPI `VPA`; Wallet `WalletName|MobileNo`; AEPS `last4 Aadhaar|IIN`; Bharat QR `IFSC|AccountNo` or `VPA`; Cash `Remarks`.
- Resp `<billFetchResponse>`: `responseCode`, `inputParams`, `billerResponse{billAmount (mandatory, numeric, ≠0, may be negative), amountOptions[].option{amountName,amountValue}, billDate (YYYY-MM-DD), billNumber (≤100, `_@./#&+-`), billPeriod (≤35), customerName (≤100, `_` alnum), dueDate}`, `additionalInfo.info[]{infoName,infoValue}`.
- Invalid: `responseCode 001` + `errorInfo.error{errorCode,errorMessage}` (e.g. `E002` Mobile number invalid).

### 2.3 Bill Payment — `extBillPayCntrl/billPayRequest/{xml,json}` (**money — user-directed only**)
- Req `<billPaymentRequest>`: `additionalInfo` (copy as-is from fetch; payment-only billers omit), `agentDeviceInfo` (dynamic), `agentId`, `amountInfo`, `billerId`, `billerAdhoc` (`true|false` **case-sensitive**, as received from MDM), `billerResponse` (echo from fetch), `customerInfo`, `inputParams`, `paymentInfo`, `paymentMethod`.
- `amountInfo`: `amount` (paise, non-negative, non-zero), `currency` (3-digit, e.g. `356`), `custConvFee` (non-negative int), `amountTags` (conditional), **`CCF1`** (see §4).
- `paymentMethod`: `paymentMode` ∈ [Cash, Internet Banking, Credit Card, Debit Card, Prepaid Card, IMPS, NEFT, UPI, Wallet, AEPS, Account Transfer, Bharat QR], `quickPay` Y/N, `splitPay` Y/N (doc's "Yes or No" wording conflicts with Y/N samples → **use Y/N**).
- `paymentInfo.info[]{infoName,infoValue}` per mode table (§2.2).
- If fetch is **MANDATORY**, reuse the **same requestId** in payment (BBPS p32).
- Resp `<ExtBillPayResponse>`: `000` → `responseReason Successful`, `txnRefId` (20/12 alnum, mandatory), `requestId`, `approvalRefNumber` (default `AB123456`), `txnRespType`, `inputParams`, `CustConvFee`, `RespAmount`, `RespBillDate`, `RespBillNumber`, `RespBillPeriod`, `RespCustomerName`, `RespDueDate`.
- Failures: `001` validation (`E031` mobile invalid; `E049` PAN mandatory ≥50k cash), `200` generic failure + `errorInfo`, `300` = **Refund** (push notification).
- RBI rule: cash ≥ ₹50,000 requires customer PAN + name on card (BBPS p45).

### 2.4 Transaction Status — `transactionStatus/fetchInfo/{xml,json}`
- Req `<transactionStatusReq>`: `trackType` ∈ [TRANS_REF_ID, MOBILE_NO, REQUEST_ID] + `trackValue` (lengths: 20|12 / 10 / 35; alnum, numeric for mobile). `fromDate`/`toDate` (YYYY-MM-DD) **mandatory when trackType = MOBILE_NO**.
- Resp `<transactionStatusResp>`: `000`/`SUCCESS` + `txnList[]{agentId, amount, billerId, txnDate, txnReferenceId, txnStatus, mobile, approvalRefNumber, inputParams/inputList, txnRespType, custConvFee, respBill*, payRequestId}` + `statusRequestId`.
- **`txnStatus` is the source of truth** (spec note p48). Observed values: SUCCESS, REFUNDED, plus AWAITED/PENDING flows upstream.
- Invalid: `205`/`FAILURE` + `V4008` No Txn ID mapped against REQUEST_ID.

### 2.5 Complaints — `extComplaints/register|track/{xml,json}` — **`ver=2.0`**
- Register req `<complaintRegistrationReq>`: `txnRefId` (20|12 alnum; mandatory for `complaintType=Transaction`), `complaintDesc` (≤255, mandatory), `complaintDisposition` (≤255, mandatory), `complaintType` (Service|Transaction, optional), `participationType` (AGENT|BILLER; mandatory if Service), `agentId` (mandatory if AGENT), `billerId` (14; mandatory if BILLER), `servReason` (≤255; mandatory if Service).
- Register resp: `complaintAssigned` (BOU e.g. `OU12`), `complaintId` (e.g. `CC01FDB0334EB11`), `responseCode`, `responseReason`, `transactionDetails`.
- Track req: `complaintId` only. Resp: `complaintId`, `complaintRemarks`, `complaintStatus` (e.g. ASSIGNED), codes.
- JSON register wraps as `{"complaintRegistrationReq":{...}}`; JSON track is flat.
- **Cooling period** before raising CMS (hours): Fastag/DTH/Mobile Prepaid = **0**; almost everything else = **24**; Agent Collection = none listed (BBPS p56–57).
- **Disposition codes** (D11–D32; codes/parents are *info only — never send them in the request*, send disposition *name* text): D11/D12/D13 service-not-received family; D21 wrong account, D22 duplicate payment, D23 wrong amount; D31 payment info not received/delayed, D32 paid-but-not-adjusted.

### 2.6 Biller Validation — `extBillValCntrl/billValidationRequest/{xml,json}`
- For payment-only billers; MDM flag `billerSupportBillValidation` = NOT_SUPPORTED (skip) / OPTIONAL / MANDATORY (must validate before pay).
- Req: `agentId`, `billerId`, `inputParams.input[]{paramName,paramValue}` (all per MDM).
- Resp: `000` → `complianceCode`, `complianceReason`, `approvalRefNo`, `additionalInfo.info[]`, optional `billerPlanResponseParam.billerPlanInfo[]{planInfo[], planType(RECOMMENDED|CURATED)}`; failure `200` + `complianceCode BVR001` etc.
- Errors: **BVR001–BVR003** = NPCI-generated (invalid account / bad param combo / recharge amount doesn't exist); **VE001–VE013** = BillAvenue (agent/biller/param validation; **VE013 = duplicate request id**). Subject to change in production.

### 2.7 Plan Pull — `extPlanMDM/planMdmRequest/{xml,json}`
- Req: `billerId` (1..n). Resp `planDetails[]{planId (1–32 alnum), billerId, categoryType, categorySubType, amountInRupees, planDesc, planAddnlInfo.paramTag[]{paramName,paramValue}, effectiveFrom, effectiveTo (yyyy-MM-dd), status(ACTIVE|DEACTIVATED)}`.
- Errors: `PP001` auth failed, `PP002` invalid ENC request, **`PP003` duplicate request id**, `PP004` internal error, `PP005` no data (shown as `responseCode 200`, sample also says P004 for no-data — doc inconsistency, mirror upstream behavior).

### 2.8 Deposit Enquiry — `enquireDeposit/fetchDetails/{xml,json}`
- Req `<depositDetailsRequest>`: `fromDate`, `toDate` (10 chars `yyyy-MM-dd` or 19 `yyyy-MM-dd HH:mm:ss`), `transType` (DR|CR), `agents.agentId[]` (0..n), `transactionId` (12|20), `requestId` (35).
  - *Doc quirk:* the table labels both date rows `<fromDate>` and says "Mandatory if Transaction id and Request Id is not null" (p77) — logic almost certainly means "when txnId/requestId **are** null". Mirror upstream, don't invent.
- Resp `<DepositEnquiryResponse>`: `000` → `instituteId`, `currentBalance`, `currency`, `transaction.entry[]{agentId,transactionId,requestId,amount,transType,datetime}`; failure `200` + `AE001 Processing error - Invalid Data.`
- JSON resp omits responseCode (sample shows only instituteId/currentBalance/currency/transaction).

### 2.9 Push notification (inbound to us)
- We configure a callback URL with BillAvenue; **POST**, encrypted with working key (same AES scheme).
- AWAITED payment responses get forwarded; final status pushed as SUCCESS/FAILURE.
- Refund push sample: `responseCode "300"`, `responseReason "Refund"`, full `ExtBillPayResponse` shape + `requestId` (BBPS p79–80).

---

## 3. Prepaid Recharge v2.4.1 — deltas only (everything else inherits §1–2)

### 3.1 Endpoints (7)
| # | API | Path |
|---|---|---|
| 1 | Biller Info | `extMdmCntrl/mdmRequestNew/{xml,json}` (same as BBPS) |
| 2 | Mobile Number Port (optional) | `extMnp/mnpRequest/{xml,json}` |
| 3 | Recharge Plan (optional, opt-in) | `extFetchPlans/fetchPlansRequest/{xml,json}` |
| 4 | Prepaid Validation (optional) | `prepaidRechargeValidation/prepaidRechargeValidationRequest/{xml,json}` |
| 5 | Bill Payment | `extBillPayCntrl/billPayRequest/{xml,json}` (same as BBPS) |
| 6 | Transaction Status | `transactionStatus/fetchInfo/{xml,json}` (same) |
| 7 | Deposit Enquiry | `enquireDeposit/fetchDetails/{xml,json}` (same) |

### 3.2 Biller Info (prepaid flavor)
- Prepaid billers: `billerCategory "Mobile Prepaid"`, `billerFetchRequiremet NOT_SUPPORTED`, `billerSupportBillValidation OPTIONAL|…`, `rechargeAmountInValidationRequest OPTIONAL|NOT_SUPPORTED`, `planMdmRequirement NOT_SUPPORTED`.
- Prepaid `billerPaymentModes` arrives as a **CSV string** (not structured list) in the XML sample: `"NEFT, ACCOUNT TRANSFER, CASH, …"`; BBPS returns structured `paymentModeInfo` — handle both.

### 3.3 MNP (optional)
- XML req: `<mnpRequest><agentId><mobileNo>`. XML resp: `currentOperator/currentLocation/currentOptBillerId/previousOperator/previousLocation/ported`.
- **JSON shape is completely different**: req `{CorporateNo, MobileNo, SystemReferenceNo, APIChecksum}`, resp `{MobileNo, SystemReferenceNo, CorpRefNo, CurrentOperator, …, Charged, Error}` — no encryption fields. Doc inconsistency; if we ever expose MNP, decide against live behavior, not this sample.

### 3.4 Recharge Plan
- Req: `billerId` + `circle` (mandatory). Resp: `rechargePlan.rechargePlansDetails[]{amount (**INR** → convert to paise before pay), description, locationName, planName, serviceProviderName, talktime, validity}`.
- Circle list (p35): Kolkata, Mumbai, Delhi, Chennai, Maharashtra, Gujrat, Andhra Pradesh, Karnataka, Tamilnadu, Kerala, Punjab, Haryana, Uttar Pradesh (West/East), Rajasthan, Madhya Pradesh, West Bengal & AN Island, Bihar & Jharkhand, Orissa, Assam, NorthEast, J&K, Uttaranchal, Himachal Pradesh, **All**.

### 3.5 Prepaid Validation
- Req: `agentId`, `billerId`, `rechargeAmount` (**rupees**), `inputParam` (mobile/DTH number), `isSpecial` (Y|N — MTNL/BSNL special recharge).
- Resp: `000` → `refId` (35), `txnRefId` (20), `inputParam`, `agentId`, `rechargeAmount`.
- **Staging test data**: validation outcome by **last 3 digits** of the number (000→success `Validation Successful`, 111→failed/any exception, 222→operator internal error, 888→successful…). Dummy status by billerId: `BILAVAIRTEL001`→RECHARGE_INPROCESS; `BILAVVODA00001`/`BILAVVI0000001`→SUCCESS after 35 s; `BILAVIDEA00001`→SUCCESS; `BILAVJIO000001`→failure.

### 3.6 Prepaid Bill Payment
- Same `<billPaymentRequest>` shape as BBPS; prepaid samples add `Location` input param (circle).
- **Staging test data (last 3 digits of mobile)**: `...000` Successful, `...111` Recharge in Process, `...222` Failure. Full table (p29): 000 success; 111 in-process; 222 invalid amount; 333 sleep 20 s + insufficient balance; 444 sleep 20 s + invalid amount; 555 sleep 20 s + success (Vodafone); 666/777 duplicate system reference failures; 888 in-process; 999 invalid amount; else validation failure.
- Failure resp example: `200` + `PRE10 Invalid Mobile / Subscriber No`.
- Failure = **fresh payment request required** (no retry of same request).

### 3.7 Payment channels × modes (prepaid, p8)
Channels = INT / MOB / AGT. Cash: AGT only. Internet Banking: INT, MOB. Cards/UPI/Wallet/IMPS/NEFT: all three. AEPS: MOB, AGT. Bharat QR: MOB, AGT. USSD: MOB. (NEFT/IMPS inactive anyway.)

---

## 4. CCF1 (BBPS p71–75) — mandatory for NCMC Recharge, Prepaid Meter, National Pension System categories; optional elsewhere

- MDM tag: `<interchangeFeeCCF1>{feeCode=CCF1, feeDirection=C2B, flatFee, percentFee, feeMinAmt, feeMaxAmt}` (min/max = reference only, not used in math).
- Formula: **`CCF1 = (amount × percentFee / 100) + flatFee`** (amount in paise).
- GST 18% on top: `CCF1 + GST = CCF1 × 1.18`, then **floor to nearest integer** (e.g. 220 → 259.6 → **259**).
- Send as `amountInfo.CCF1` alongside `amount`; response echoes `<CustConvFee>259</CustConvFee>`.
- Refund of CCF1 on credit adjustment returns to COU pool in a later settlement cycle.

---

## 5. Rewrite checklist distilled (spec → code obligations)

1. Envelope: AES-128-CBC-PKCS5, 35-char `requestId` (27+YDDDhhmm), `ver` 1.0 / **2.0 complaints only**, per-AI accessCode/instituteId/working-key from env.
2. Client timeout 300 s (±15) for every BillAvenue call; edge already 310 s.
3. Success = `000` for the call; **payment success = `txnStatus` from Transaction Status**; FORWARD = success, reversal = refund; AWAITED → hold funds, poll status after 15 min.
4. MDM cache (≤15 calls/AI/day) — fetch/payment/validation must run against **current** MDM params.
5. Dynamic `agentDeviceInfo` per channel (MOB→ip/imei/os/app; INT→ip/mac); never static.
6. Amounts: paise on the wire; Plan API INR→paise; Prepaid Validation rupees; CCF1 formula + GST + floor.
7. > ₹50k rules: remitter block mandatory; CASH → PAN; PaymentRefId always; Payment Account Info pipe/VPA-`@` rules; category/channel mode disables.
8. Validation anchors: agentId 20, billerId 14, mobile 10 starting 6789, PAN/Adhaar formats — reject locally with 400 before paying upstream.
9. Complaints `ver=2.0`, disposition = name text (codes info-only), cooling periods (0 h Fastag/DTH/prepaid, 24 h rest).
10. Duplicate-request discipline upstream: `VE013`, `PP003` → our requestId generator must guarantee uniqueness.
11. Staging test-data conventions (prepaid last-3-digits) belong in tests only, never in prod paths.
12. Push callback endpoint must accept **encrypted** POST (same AES scheme) — inbound decrypt path.

## 6. Known doc inconsistencies (mirror live behavior when we hit them)
- `quickPay`/`splitPay`: "Yes or No (case sensitive)" vs samples `Y`/`N` → use Y/N.
- MNP JSON ≠ MNP XML (different field set entirely).
- Plan Pull no-data: sample uses `P004` while the table says `PP005`.
- Deposit Enquiry: duplicate `<fromDate>` label for the `toDate` row + inverted-sounding condition.
- Prepaid `billerPaymentModes` CSV vs BBPS structured list.
- Prepaid validation test table lists 222 twice with different meanings (p28–29).
