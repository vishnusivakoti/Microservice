// Exact backend DTO shapes (discovered from the bbps service source, 2026-12-30).

/* ------------------------------------------------------------ Billers */

export interface InputParam {
  paramName: string
  dataType: string | null
  isOptional: boolean | null
  minLength: number | null
  maxLength: number | null
}

export interface BillerCategory {
  categoryName: string
}

/** GET /api/v1/billavenue/biller-info/full */
export interface BillerDetail {
  billerId: string
  billerName: string
  billerCategory: string
  billerAdhoc: string | null
  billerPaymentExactness: string | null
  /** Legacy MDM typo — exact wire spelling. MANDATORY | OPTIONAL | NOT_SUPPORTED */
  billerFetchRequiremet: string | null
  billerSupportBillValidation: string | null
  inputParams: InputParam[] | null
}

/** GET /api/v1/billavenue/biller-info/all */
export interface BillerSummary {
  billerId: string
  billerName: string
  billerCategory: string
  inputParams: InputParam[] | null
}

/**
 * Structured CCF1 fee block of GET /biller-info/{billerId} — remediation
 * guide §5/P1 (2026-12-30): six doc fields as strings, doc order; `{}` when
 * the biller carries no fee block (was legacy's whitespace string).
 */
export interface InterchangeFeeCCF1 {
  feeCode?: string | null
  feeDirection?: string | null
  flatFee?: string | null
  percentFee?: string | null
  feeMinAmt?: string | null
  feeMaxAmt?: string | null
}

/** Raw MDM detail behind GET /biller-info/{billerId} (open shape + fee block). */
export interface BillerMdmInfo {
  billerId?: string
  billerName?: string
  billerCategory?: string
  interchangeFeeCCF1?: InterchangeFeeCCF1
  [key: string]: unknown
}

/* --------------------------------------------------------- Bill fetch */

export interface FetchInput {
  paramName: string
  paramValue: string
}

export interface BillFetchRequest {
  agentId?: string
  agentDeviceInfo?: { ip?: string; initChannel?: string; mac?: string }
  customerInfo: {
    customerMobile: string
    customerEmail?: string
    customerAdhaar?: string
    customerPan?: string
  }
  billerId: string
  inputParams: { input: FetchInput[] }
}

export interface AmountOption {
  amountName: string
  amountValue: string
}

export interface BillerResponse {
  amountOptions?: { option: AmountOption[] } | null
  billAmount: string | null
  billDate: string | null
  billNumber: string | null
  billPeriod: string | null
  customerName: string | null
  dueDate: string | null
}

export interface ErrorEntry {
  errorCode: string
  errorMessage: string
}

export interface BillFetchResponse {
  responseCode: string
  requestId: string
  inputParams?: { input: FetchInput[] } | null
  billerResponse: BillerResponse | null
  additionalInfo?: { info: { infoName: string; infoValue: string }[] } | null
  errorInfo?: { error: ErrorEntry[] } | null
}

/* ----------------------------------------------------- Bill validation */

export interface BillValidationRequest {
  agentId?: string
  billerId: string
  inputParams: { input: FetchInput[] }
}

/** One planInfo row — plan catalogue keys (doc JSON 3233–3276): Plan_Id,
 *  Plan_Name, Plan_Amount_In_Rupees. */
export interface PlanInfoRow {
  infoName: string
  infoValue: string
}

/** One plan of billerPlanInfo: RECOMMENDED | CURATED | … + its rows. */
export interface BillerPlan {
  planType: string
  planInfo: PlanInfoRow[] | null
}

/**
 * Validation plan block — remediation guide §6: the DTH validation response
 * carries the recommended plan here, and the payment must forward it as
 * `planDetailsType { Id, type }` (backend copies it to <planDetails>).
 */
export interface BillerPlanResponseParam {
  billerPlanInfo: BillerPlan[] | null
}

export interface BillValidationResponse {
  approvalRefNo: string | null
  responseCode: string
  responseReason: string | null
  complianceCode: string | null
  complianceReason: string | null
  additionalInfo?: { info: { infoName: string; infoValue: string }[] } | null
  billerPlanResponseParam?: BillerPlanResponseParam | null
  errorInfo?: { error: ErrorEntry[] } | null
}

/* ---------------------------------------------------------- Plan pull */

/** One plan row of GET /plan-pull/{billerId} (doc 3298–3320). */
export interface PlanPullDetail {
  planId: string | null
  billerId: string | null
  categoryType: string | null
  categorySubType: string | null
  /** String on the wire (legacy parity): "500.0" rupees. */
  amountInRupees: string | null
  planDesc: string | null
  planAddnlInfo?: { paramTag: { paramName: string; paramValue: string }[] } | null
  effectiveFrom: string | null
  effectiveTo: string | null
  status: string | null
}

/** GET /api/v1/billavenue/plan-pull/{billerId} — 400 on failure (legacy no-catch). */
export interface PlanPullResponse {
  responseCode: string | null
  planDetails: PlanPullDetail[] | null
  errorInfo?: { error: ErrorEntry[] } | null
}

/* ------------------------------------------------------- CCF1 preview */

export interface Ccf1PreviewResponse {
  billerId: string
  billerCategory: string | null
  ccf1Mandatory: boolean
  amount: number
  flatFee: string | null
  percentFee: string | null
  feeSource: string | null
  ccf1: string | null
  totalAmount: number | null
}

/* ------------------------------------------------ Payment (v2 builder) */

export interface GeneratePaymentRequest {
  billFetchRequest: {
    agentId?: string
    agentDeviceInfo?: { ip?: string; initChannel?: string; mac?: string }
    customerInfo: {
      customerMobile: string
      REMITTER_NAME?: string
      customerEmail?: string
      customerAdhaar?: string
      customerPan?: string
    }
    billerId: string
    inputParams: { input: FetchInput[] }
  }
  billFetchResponse: BillFetchResponse & {
    billerId?: string
  }
  paymentMode?: string
  selectedAmountOption?: string
  paidAmount?: string
}

export interface AmountInfo {
  amount: number
  currency?: number
  custConvFee?: number
  CCF1?: string
  amountTags?: { tagName: string; tagValue: string }[]
}

/** Response of generate-payment-request; request of bill-payment. */
export interface BillPaymentRequest {
  agentId?: string
  billerId: string
  billerAdhoc?: boolean
  agentDeviceInfo?: unknown
  customerInfo?: Record<string, unknown>
  inputParams?: { input: FetchInput[] }
  billerResponse?: BillerResponse | null
  additionalInfo?: unknown
  planDetails?: unknown
  paymentRefId?: string
  amountInfo: AmountInfo
  paymentMethod?: { paymentMode: string; quickPay?: string; splitPay?: string }
  paymentInfo?: unknown
  paidAmount?: string
  planDetailsType?: { Id?: string; type?: string }
}

export interface BillPaymentResponse {
  responseCode: string
  responseReason: string | null
  txnRefId: string | null
  requestId: string | null
  approvalRefNumber: string | null
  txnRespType: string | null
  respAmount: string | null
  respBillDate: string | null
  respBillNumber: string | null
  respCustomerName: string | null
  custConvFee: string | null
  errorInfo?: { error: ErrorEntry[] } | null
  vErrorRootVO?: { error: ErrorEntry[] } | null
}

/* -------------------------------------------------- Transaction status */

export interface TransactionStatusRequest {
  trackType: 'TRANS_REF_ID' | 'MOBILE_NO' | 'REQUEST_ID'
  trackValue: string
  fromDate?: string
  toDate?: string
}

export interface TxnInfo {
  agentId: string | null
  amount: string | null
  billerId: string | null
  txnDate: string | null
  txnReferenceId: string | null
  txnStatus: string | null
  mobile: string | null
  approvalRefNumber: string | null
  inputParams?: { paramName: string; paramValue: string }[] | null
  txnRespType: string | null
  custConvFee: string | null
  respBillNumber: string | null
  respBillPeriod: string | null
  respCustomerName: string | null
  respDueDate: string | null
}

export interface TransactionStatusResponse {
  responseCode: string
  responseReason: string | null
  txnList: TxnInfo[] | null
  errorInfo?: { error: ErrorEntry[] } | null
}

/* -------------------------------------------------- Payment history v2 */

/** GET /api/v2/billavenue/transactions */
export interface PaymentRecord {
  id: number
  /** LocalDateTime array timestamp: [y, m, d, h, min, s, nanos] */
  createdAt: number[] | string | null
  billerName: string | null
  consumerNumber: string | null
  txnRefId: string | null
  requestId: string | null
  respAmount: string | null
  paymentMode: string | null
  responseCode: string | null
  responseReason: string | null
}

/* ------------------------------------------ Own-DB transactions (v1) */

export interface Transaction {
  id: number
  userId: number
  billerId: string | null
  billerName: string | null
  transactionRefId: string | null
  requestId: string | null
  amount: string | null
  customerMobile: string | null
  consumerNumber: string | null
  billNumber: string | null
  paymentMode: string | null
  paymentChannel: string | null
  status: string | null
  responseCode: string | null
  responseMessage: string | null
  /** @JsonFormat yyyy-MM-dd'T'HH:mm:ss */
  transactionDate: string | null
}

/* ---------------------------------------------------------- Complaints */

export interface ComplaintDisposition {
  code: string
  name: string
  parentDisposition: string | null
}

export interface ComplaintRegistrationRequest {
  complaintType?: string
  participationType?: string
  agentId?: string
  txnRefId: string
  billerId?: string
  complaintDesc: string
  servReason?: string
  complaintDisposition: string
  customerMobile?: string
  fromDate?: string
  toDate?: string
}

export interface ComplaintRegistrationResponse {
  complaintAssigned: string | null
  complaintId: string | null
  responseCode: string | null
  responseReason: string | null
  errorInfo?: { error: ErrorEntry[] } | null
}

export interface ComplaintTrackingRequest {
  complaintId: string
}

export interface ComplaintTrackingResponse {
  complaintAssigned: string | null
  complaintId: string | null
  complaintRemarks: string | null
  responseCode: string | null
  responseReason: string | null
  complaintStatus: string | null
  errorInfo?: { error: ErrorEntry[] } | null
}
