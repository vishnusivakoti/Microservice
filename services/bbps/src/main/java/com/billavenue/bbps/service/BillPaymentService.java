package com.billavenue.bbps.service;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import com.billavenue.bbps.config.BillAvenueConfig;
import com.billavenue.bbps.dto.BillAvenueApiResponse;
import com.billavenue.bbps.dto.BillPaymentRequest;
import com.billavenue.bbps.dto.BillPaymentResponse;
import com.billavenue.bbps.dto.GeneratePaymentRequest;
import com.billavenue.bbps.entity.BillPayment;
import com.billavenue.bbps.entity.BillPaymentInputParam;
import com.billavenue.bbps.entity.BillerInfo;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.BillPaymentRepository;
import com.billavenue.bbps.repository.BillerInfoRepository;
import com.billavenue.bbps.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;

/**
 * Bill Payment (money) — 1:1 port of the legacy {@code NewBillPaymentService}
 * (read the legacy source in full before changing anything here).
 *
 * <ul>
 *   <li>{@link #generatePaymentRequest(GeneratePaymentRequest)} — local
 *       mapping only, <b>no upstream call</b>: builds the
 *       {@code billPaymentRequest} from the fetch pair, reuses the fetch
 *       requestId as {@code paymentRefId} when the biller's fetch requirement
 *       is MANDATORY (doc line 1552), picks the selected/first amount option
 *       (incl. the MAHA late/early special cases), paymentInfo
 *       {@code Remarks/Received};</li>
 *   <li>{@link #makePayment(BillPaymentRequest)} — encrypt XML → POST
 *       form-urlencoded ({@code accessCode, encRequest, requestId, ver=1.0,
 *       instituteId}) to {@code {base}/extBillPayCntrl/billPayRequest/xml}
 *       (no query string), <b>3× retry with the SAME requestId</b> (payments
 *       are idempotent — a fresh id could double-charge; legacy comment
 *       lines 278-280) → decrypt → JAXB → requestId overwritten with the id
 *       used → auth-gated audit save → success SMS;</li>
 *   <li>transport failures → exact legacy messages
 *       ({@code "Failed to process payment: …"}, access-denied
 *       {@code "… Please check the transaction status before retrying."}).</li>
 * </ul>
 *
 * <p><b>Document-driven fixes over legacy</b> (reported to the user):</p>
 * <ul>
 *   <li><b>P1</b> — legacy hardcoded agentId {@code CC01CC01513515340681}
 *       (legacy line 220) → {@code config.agentId} (same env value);</li>
 *   <li><b>P2</b> — legacy hardcoded device defaults ip
 *       {@code 192.168.2.183} / mac {@code 01-23-45-67-89-ab} (legacy lines
 *       240/243) → config (🔧 approved);</li>
 *   <li><b>P3</b> — doc line 997: {@code PaymentRefId} is mandatory for ALL
 *       transactions. Legacy only set the transport {@code requestId} from
 *       {@code paymentRefId} and left the XML {@code <paymentRefId>} element
 *       absent for callers that skipped {@code /generate-payment-request}.
 *       Now an empty {@code paymentRefId} is populated with the generated id
 *       <b>before marshalling</b> so the tag is always present — the frontend
 *       flow (always sends one) produces byte-identical XML.</li>
 * </ul>
 *
 * <p><b>Deliberately NOT validated locally</b> — the CU enforces the document
 * rules (E031 mobile, E049 PAN ≥ ₹50k cash, amount/paymentMode formats);
 * local checks would strip the real upstream requestId and break byte-compat
 * (same principle as slice 3, evidence: doc lines 1811-2133 describe
 * server-side validations).</p>
 */
@Service
public class BillPaymentService {

    private static final Logger log = LoggerFactory.getLogger(BillPaymentService.class);

    private static final int MAX_ATTEMPTS = 3;

    private final BillAvenueConfig config;
    private final EncryptionService encryptionService;
    private final RequestIdGenerator requestIdGenerator;
    private final RestTemplate restTemplate;
    private final BillerInfoRepository billerInfoRepository;
    private final BillerInfoService billerInfoService;
    private final BillPaymentRepository billPaymentRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final SmsService smsService;
    private final CCF1CalculationService ccf1CalculationService;
    private final ValidationLinkStore validationLinkStore;

    /**
     * @param config               BillAvenue endpoints/credentials/device defaults
     * @param encryptionService    envelope crypto
     * @param requestIdGenerator   35-char request id generator
     * @param restTemplate         upstream client (300 s read timeout)
     * @param billerInfoRepository MDM cache (billerAdhoc / fetch requirement)
     * @param billerInfoService    MDM cache + refresh path (remediation guide
     *                             §2/P0: resolve-and-persist when the row is
     *                             missing so validation/fee rules are known)
     * @param billPaymentRepository audit store
     * @param userRepository       user lookup for the auth-gated save
     * @param objectMapper         raw mapper (JSON parity)
     * @param smsService           success-SMS side channel (never throws)
     * @param ccf1CalculationService NBBL CCF1 fee calculation (doc 3601–3624)
     * @param validationLinkStore  validation→payment requestId link (E136 fix,
     *                             live-proven 2026-12-28)
     */
    public BillPaymentService(final BillAvenueConfig config,
                              final EncryptionService encryptionService,
                              final RequestIdGenerator requestIdGenerator,
                              final RestTemplate restTemplate,
                              final BillerInfoRepository billerInfoRepository,
                              final BillerInfoService billerInfoService,
                              final BillPaymentRepository billPaymentRepository,
                              final UserRepository userRepository,
                              final ObjectMapper objectMapper,
                              final SmsService smsService,
                              final CCF1CalculationService ccf1CalculationService,
                              final ValidationLinkStore validationLinkStore) {
        this.config = config;
        this.encryptionService = encryptionService;
        this.requestIdGenerator = requestIdGenerator;
        this.restTemplate = restTemplate;
        this.billerInfoRepository = billerInfoRepository;
        this.billerInfoService = billerInfoService;
        this.billPaymentRepository = billPaymentRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.smsService = smsService;
        this.ccf1CalculationService = ccf1CalculationService;
        this.validationLinkStore = validationLinkStore;
    }

    /**
     * Resolves the biller's master data for a payment-critical decision —
     * cache first, then the shared MDM refresh path (remediation guide §2/P0).
     *
     * <p>The payment path used to read only {@code biller_info}: a biller that
     * had never been added reached payment with no validation flag (the E136
     * correlation was skipped) and no {@code <interchangeFeeCCF1>} block (the
     * shared default fees were applied) — live-reproduced 2026-12-30 on
     * {@code OU12ADDN0NAT01} and {@code STAT00001NATUM}. One refresh on a
     * cache miss supplies both; a failed refresh keeps the legacy fallback
     * (fresh id / no adhoc / CU-side rejection) instead of failing the
     * request, because the MDM quota is 15 calls per institution per 24 h.</p>
     *
     * @param billerId biller being paid
     * @return the cached or freshly persisted row, never {@code null}
     *         (empty when neither the cache nor the MDM has it)
     */
    private Optional<BillerInfo> resolveBillerInfo(final String billerId) {
        final Optional<BillerInfo> cached = billerInfoRepository.findById(billerId);
        if (cached.isPresent()) {
            return cached;
        }
        final Optional<BillerInfo> refreshed = billerInfoService.resolveAndPersist(billerId);
        return refreshed != null ? refreshed : Optional.empty();
    }

    /**
     * Builds the {@code billPaymentRequest} from a fetch pair — local
     * computation only (no BillAvenue call), byte-compatible with the legacy
     * output (captured live 2026-12-27).
     *
     * @param request fetch request + fetch response + payment mode
     * @return fully populated payment request
     */
    public BillPaymentRequest generatePaymentRequest(final GeneratePaymentRequest request) {
        log.info("Generating payment request for billerId: {}",
                request.getBillFetchResponse().getBillerId());

        final BillPaymentRequest paymentRequest = new BillPaymentRequest();

        // Set from bill fetch request (legacy hardcodes adhoc=true here —
        // makePayment later overwrites it from the MDM cache; replicate).
        paymentRequest.setBillerAdhoc(true);

        // Default agent id / device info from config when the client omits
        // them — fetch() (BillFetchService L302-328) and makePayment()
        // (L378-428) already do exactly this; legacy's UI hard-coded both
        // fields, so the unconditional dereference below only ever ran on
        // requests that carried them. A client that treats agent identity as
        // server-owned config hit an NPE → catch-all 500 here (live-proven
        // 2026-12-30). Defaulting the id in place also feeds the E136
        // validation-link lookup further down (L264), which must key on the
        // same config agent id BillValidationService.remember() stored.
        final GeneratePaymentRequest.BillFetchRequest fetchRequest = request.getBillFetchRequest();
        if (fetchRequest.getAgentId() == null || fetchRequest.getAgentId().isEmpty()) {
            fetchRequest.setAgentId(config.getAgentId());
        }
        paymentRequest.setAgentId(fetchRequest.getAgentId());

        // Set device info from bill fetch request
        if (fetchRequest.getAgentDeviceInfo() == null) {
            fetchRequest.setAgentDeviceInfo(new GeneratePaymentRequest.AgentDeviceInfo());
        }
        if (fetchRequest.getAgentDeviceInfo().getInitChannel() == null) {
            fetchRequest.getAgentDeviceInfo().setInitChannel("AGT");
        }
        if (fetchRequest.getAgentDeviceInfo().getIp() == null) {
            fetchRequest.getAgentDeviceInfo().setIp(config.getDefaultDeviceIp());
        }
        if (fetchRequest.getAgentDeviceInfo().getMac() == null) {
            fetchRequest.getAgentDeviceInfo().setMac(config.getDefaultDeviceMac());
        }
        final BillPaymentRequest.AgentDeviceInfo deviceInfo = new BillPaymentRequest.AgentDeviceInfo();
        deviceInfo.setIp(fetchRequest.getAgentDeviceInfo().getIp());
        deviceInfo.setInitChannel(fetchRequest.getAgentDeviceInfo().getInitChannel());
        deviceInfo.setMac(fetchRequest.getAgentDeviceInfo().getMac());
        paymentRequest.setAgentDeviceInfo(deviceInfo);

        // Set customer info from bill fetch request
        final BillPaymentRequest.CustomerInfo customerInfo = new BillPaymentRequest.CustomerInfo();
        customerInfo.setCustomerMobile(request.getBillFetchRequest().getCustomerInfo().getCustomerMobile());
        customerInfo.setREMITTER_NAME(request.getBillFetchRequest().getCustomerInfo().getREMITTER_NAME());
        customerInfo.setCustomerEmail(request.getBillFetchRequest().getCustomerInfo().getCustomerEmail());
        customerInfo.setCustomerAdhaar(request.getBillFetchRequest().getCustomerInfo().getCustomerAdhaar());
        customerInfo.setCustomerPan(request.getBillFetchRequest().getCustomerInfo().getCustomerPan());
        paymentRequest.setCustomerInfo(customerInfo);

        // Set biller info - use billerId from request if not in response
        // (the fetch response DTO has no billerId element — legacy
        // BillFetchResponse.java — so this always falls back to the request)
        String billerId = request.getBillFetchResponse().getBillerId();
        if (billerId == null || billerId.isEmpty()) {
            billerId = request.getBillFetchRequest().getBillerId();
        }
        paymentRequest.setBillerId(billerId);

        // Set input params
        final BillPaymentRequest.InputParams inputParams = new BillPaymentRequest.InputParams();
        final List<BillPaymentRequest.Input> inputs = new ArrayList<>();
        for (final GeneratePaymentRequest.InputParam param
                : request.getBillFetchResponse().getInputParams().getInput()) {
            final BillPaymentRequest.Input input = new BillPaymentRequest.Input();
            input.setParamName(param.getParamName());
            input.setParamValue(param.getParamValue());
            inputs.add(input);
        }
        inputParams.setInput(inputs);
        paymentRequest.setInputParams(inputParams);

        // Set biller response
        final BillPaymentRequest.BillerResponse billerResponse = new BillPaymentRequest.BillerResponse();
        billerResponse.setBillAmount(request.getBillFetchResponse().getBillerResponse().getBillAmount());
        billerResponse.setBillNumber(request.getBillFetchResponse().getBillerResponse().getBillNumber());
        billerResponse.setCustomerName(request.getBillFetchResponse().getBillerResponse().getCustomerName());
        billerResponse.setBillDate(request.getBillFetchResponse().getBillerResponse().getBillDate());
        billerResponse.setDueDate(request.getBillFetchResponse().getBillerResponse().getDueDate());
        billerResponse.setBillPeriod(request.getBillFetchResponse().getBillerResponse().getBillPeriod());

        // Set amountOptions if present
        if (request.getBillFetchResponse().getBillerResponse().getAmountOptions() != null) {
            final BillPaymentRequest.AmountOptions amountOptions = new BillPaymentRequest.AmountOptions();
            final List<BillPaymentRequest.Option> options = new ArrayList<>();
            for (final GeneratePaymentRequest.Option option
                    : request.getBillFetchResponse().getBillerResponse().getAmountOptions().getOption()) {
                final BillPaymentRequest.Option opt = new BillPaymentRequest.Option();
                opt.setAmountName(option.getAmountName());
                opt.setAmountValue(option.getAmountValue());
                options.add(opt);
            }
            amountOptions.setOption(options);
            billerResponse.setAmountOptions(amountOptions);
        }

        paymentRequest.setBillerResponse(billerResponse);

        // Set additional info
        if (request.getBillFetchResponse().getAdditionalInfo() != null) {
            final BillPaymentRequest.AdditionalInfo additionalInfo = new BillPaymentRequest.AdditionalInfo();
            final List<BillPaymentRequest.Info> infos = new ArrayList<>();
            for (final GeneratePaymentRequest.Info info
                    : request.getBillFetchResponse().getAdditionalInfo().getInfo()) {
                final BillPaymentRequest.Info infoItem = new BillPaymentRequest.Info();
                infoItem.setInfoName(info.getInfoName());
                infoItem.setInfoValue(info.getInfoValue());
                infos.add(infoItem);
            }
            additionalInfo.setInfo(infos);
            paymentRequest.setAdditionalInfo(additionalInfo);
        }

        // If the biller requires a mandatory fetch, BBPS requires the payment to reuse
        // the fetch requestId (doc line 1552; otherwise BillAvenue answers E210
        // "No fetch data found for given ref id"). For payment-only billers a
        // fresh unique ID is generated.
        final Optional<BillerInfo> billerInfoOpt =
                resolveBillerInfo(request.getBillFetchRequest().getBillerId());
        final boolean fetchMandatory = billerInfoOpt.isPresent()
                && "MANDATORY".equalsIgnoreCase(billerInfoOpt.get().getBillerFetchRequirement());
        final String fetchRequestId = request.getBillFetchResponse().getRequestId();
        String paymentRefId;
        if (fetchMandatory && fetchRequestId != null && !fetchRequestId.isEmpty()) {
            // doc line 1552 — the fetch id reuse wins (byte-pinned behavior)
            paymentRefId = fetchRequestId;
        } else {
            paymentRefId = requestIdGenerator.generate();
            // E136 link (live-proven 2026-12-28; gate removed 2026-12-30 per
            // the UAT remediation guide §3): the payment reuses the stored
            // validation id whenever a *fresh* successful validation exists
            // for (agent, biller, input signature) — the previous condition
            // also required the cached biller row to say MANDATORY, so any
            // biller missing from biller_info silently skipped the
            // correlation and the CU answered E136 "Bill Validation not been
            // called" (live: OU12ADDN0NAT01). Fetch-MANDATORY billers keep
            // the doc-1552 fetch id (the branch above); an absent or expired
            // link leaves the fresh id and the CU still rejects the payment
            // itself, so nothing is guessed here.
            final String storedValidationId = validationLinkStore.find(
                    request.getBillFetchRequest().getAgentId(),
                    billerId,
                    ValidationLinkStore.signature(
                            request.getBillFetchResponse().getInputParams() == null ? null
                                    : request.getBillFetchResponse().getInputParams().getInput(),
                            GeneratePaymentRequest.InputParam::getParamName,
                            GeneratePaymentRequest.InputParam::getParamValue));
            if (storedValidationId != null && !storedValidationId.isEmpty()) {
                log.info("generate: linking paymentRefId to validation requestId: {}",
                        storedValidationId);
                paymentRefId = storedValidationId;
            }
        }
        paymentRequest.setPaymentRefId(paymentRefId);

        // Determine payment amount based on selected option
        String paymentAmount = request.getBillFetchResponse().getBillerResponse().getBillAmount();
        final List<BillPaymentRequest.AmountTag> amountTags = new ArrayList<>();

        if (request.getBillFetchResponse().getBillerResponse().getAmountOptions() != null
                && !request.getBillFetchResponse().getBillerResponse().getAmountOptions().getOption().isEmpty()) {

            String targetOptionName;

            if (request.getSelectedAmountOption() != null) {
                targetOptionName = request.getSelectedAmountOption();
            } else {
                if ("MAHA00000LAT01".equals(billerId)) {
                    targetOptionName = "Late Payment Amount";
                } else if ("MAHA00000TES01".equals(billerId)) {
                    targetOptionName = "Early Payment Amount";
                } else {
                    targetOptionName = request.getBillFetchResponse().getBillerResponse()
                            .getAmountOptions().getOption().get(0).getAmountName();
                }
            }

            for (final GeneratePaymentRequest.Option option
                    : request.getBillFetchResponse().getBillerResponse().getAmountOptions().getOption()) {
                if (option.getAmountName().equals(targetOptionName)) {
                    paymentAmount = option.getAmountValue();
                    final BillPaymentRequest.AmountTag tag = new BillPaymentRequest.AmountTag();
                    tag.setTagName(option.getAmountName());
                    tag.setTagValue(option.getAmountValue());
                    amountTags.add(tag);
                    break;
                }
            }
        }

        // Exact-and-above user amount (fix 2, user decision 2026-12-27):
        // when the agent typed an amount (billerPaymentExactness = "Exact and
        // above") it wins over the fetched/selected amount — same
        // "client-provided value always wins" rule as CCF1. Named amount
        // tags are dropped so the wire carries exactly one amount. For
        // "Exact" billers the field is simply absent and the fetched amount
        // is taken directly (unchanged behavior).
        final String userAmount =
                request.getPaidAmount() != null ? request.getPaidAmount().trim() : "";
        if (!userAmount.isEmpty()) {
            if (!userAmount.matches("\\d+")) {
                throw new BillAvenueException(
                        "paidAmount must be a whole number (paise): " + userAmount);
            }
            paymentAmount = userAmount;
            amountTags.clear();
        }

        // Set amount info
        final BillPaymentRequest.AmountInfo amountInfo = new BillPaymentRequest.AmountInfo();
        amountInfo.setAmount(Long.parseLong(paymentAmount));
        amountInfo.setCurrency(356);
        amountInfo.setCustConvFee(0);
        if (!amountTags.isEmpty()) {
            amountInfo.setAmountTags(amountTags);
        }
        paymentRequest.setAmountInfo(amountInfo);

        // Set payment method
        final BillPaymentRequest.PaymentMethod paymentMethod = new BillPaymentRequest.PaymentMethod();
        paymentMethod.setPaymentMode(request.getPaymentMode() != null ? request.getPaymentMode() : "Cash");
        paymentMethod.setQuickPay("N");
        paymentMethod.setSplitPay("N");
        paymentRequest.setPaymentMethod(paymentMethod);

        // Set payment info
        final BillPaymentRequest.PaymentInfo paymentInfo = new BillPaymentRequest.PaymentInfo();
        final List<BillPaymentRequest.Info> paymentInfoList = new ArrayList<>();
        final BillPaymentRequest.Info remarksInfo = new BillPaymentRequest.Info();
        remarksInfo.setInfoName("Remarks");
        remarksInfo.setInfoValue("Received");
        paymentInfoList.add(remarksInfo);
        paymentInfo.setInfo(paymentInfoList);
        paymentRequest.setPaymentInfo(paymentInfo);

        log.info("Payment request generated successfully with paymentRefId: {}, amount: {}",
                paymentRefId, paymentAmount);
        return paymentRequest;
    }

    /**
     * Executes the bill payment against BillAvenue CU.
     *
     * @param request payment request (defaults applied in place, legacy-style)
     * @return parsed payment response with the requestId used set
     * @throws BillAvenueException on upstream/gateway failures (exact legacy
     *         messages)
     */
    public BillPaymentResponse makePayment(final BillPaymentRequest request) {

        log.info("=== Starting Bill Payment for Biller ID: {} ===", request.getBillerId());

        // P1: legacy hardcoded the agent id literal → config (same env value).
        if (request.getAgentId() == null || request.getAgentId().isEmpty()) {
            request.setAgentId(config.getAgentId());
        }

        // DTH recommended plan (remediation guide §6/§8): the plan offered by
        // the validation must survive onto the wire when the client forwards
        // it. Legacy never populated <planDetails> (no setPlanDetails in the
        // legacy source) but the doc's own UAT payment example (Val&Pay!F3)
        // carries <planDetails><Id>123</Id><type>RECOMMENDED</type></planDetails>
        // — case and nesting exactly as shown, including the capital Id. The
        // JSON-only planDetailsType key (fix 4, @XmlTransient) is therefore
        // copied into the propOrder-declared planDetails element here, so the
        // element lands in legacy's own wire position (after additionalInfo,
        // before paymentRefId). Both absent → nothing is marshalled → the
        // outbound XML stays byte-identical to legacy (NON_NULL).
        if (request.getPlanDetails() == null && request.getPlanDetailsType() != null) {
            log.info("Forwarding planDetailsType to the wire as <planDetails>: Id={}, type={}",
                    request.getPlanDetailsType().getId(),
                    request.getPlanDetailsType().getType());
            request.setPlanDetails(request.getPlanDetailsType());
        }

        // Resolve the biller's master data (cache → MDM refresh on a miss,
        // remediation guide §2/P0) — it feeds the billerAdhoc flag, the E136
        // correlation and the CCF1 fee block below.
        final Optional<BillerInfo> billerInfoOpt = resolveBillerInfo(request.getBillerId());
        if (billerInfoOpt.isPresent()) {
            final String adhocValue = billerInfoOpt.get().getBillerAdhoc();
            request.setBillerAdhoc("true".equalsIgnoreCase(adhocValue));
        } else {
            request.setBillerAdhoc(false);
        }

        // E136 link (live-proven 2026-12-28; gate removed 2026-12-30 per the
        // UAT remediation guide §3): the payment's requestId must equal the
        // preceding validation's envelope id (no doc field exists for it —
        // the validation response carries no id — so the link is server-side
        // via ValidationLinkStore). Applied whenever a fresh successful
        // validation exists for (agent, biller, input signature), instead of
        // also requiring the cached row to say validation=MANDATORY: that
        // extra condition skipped the correlation for every biller absent
        // from biller_info (live E136 on OU12ADDN0NAT01). Fetch-MANDATORY
        // billers keep the doc-1552 fetch id (client-supplied paymentRefId
        // wins there); with no stored — or an expired — validation the
        // client id is kept and the CU answers E136 itself (unchanged
        // behaviour).
        final boolean fetchMandatory = billerInfoOpt.isPresent()
                && "MANDATORY".equalsIgnoreCase(billerInfoOpt.get().getBillerFetchRequirement());
        if (!fetchMandatory) {
            final String storedValidationId = validationLinkStore.find(
                    request.getAgentId(),
                    request.getBillerId(),
                    ValidationLinkStore.signature(
                            request.getInputParams() == null ? null
                                    : request.getInputParams().getInput(),
                            BillPaymentRequest.Input::getParamName,
                            BillPaymentRequest.Input::getParamValue));
            if (storedValidationId != null && !storedValidationId.isEmpty()) {
                log.info("Linking payment to validation requestId: {}", storedValidationId);
                request.setPaymentRefId(storedValidationId);
            }
        }

        // P2: legacy literals → config (document allows default MACs).
        if (request.getAgentDeviceInfo() == null) {
            request.setAgentDeviceInfo(new BillPaymentRequest.AgentDeviceInfo());
        }
        if (request.getAgentDeviceInfo().getInitChannel() == null) {
            request.getAgentDeviceInfo().setInitChannel("AGT");
        }
        if (request.getAgentDeviceInfo().getIp() == null) {
            request.getAgentDeviceInfo().setIp(config.getDefaultDeviceIp());
        }
        if (request.getAgentDeviceInfo().getMac() == null) {
            request.getAgentDeviceInfo().setMac(config.getDefaultDeviceMac());
        }

        // Exact-and-above user amount (fix 2): honored on the direct-payment
        // path too — a client may POST /bill-payment without ever calling
        // /generate-payment-request. Applied BEFORE currency default, CCF1
        // and the >₹50k remitter check so every downstream rule sees the
        // final amount. Client-provided value always wins (same rule as CCF1).
        final String userAmount =
                request.getPaidAmount() != null ? request.getPaidAmount().trim() : "";
        if (!userAmount.isEmpty()) {
            if (!userAmount.matches("\\d+")) {
                throw new BillAvenueException(
                        "paidAmount must be a whole number (paise): " + userAmount);
            }
            if (request.getAmountInfo() == null) {
                request.setAmountInfo(new BillPaymentRequest.AmountInfo());
            }
            request.getAmountInfo().setAmount(Long.parseLong(userAmount));
            log.info("paidAmount override applied: {} paise (billerId: {})",
                    userAmount, request.getBillerId());
        }

        // Set currency default
        if (request.getAmountInfo() != null && request.getAmountInfo().getCurrency() == null) {
            request.getAmountInfo().setCurrency(356);
        }

        // CCF1 auto-calc (doc 3563–3727): the optional <CCF1> tag is
        // MANDATORY for the NCMC Recharge, Prepaid Meter and National
        // Pension System categories (3566–3568 — resolved from the MDM
        // biller_category with an ID-prefix fallback, see below; the doc's
        // payment example line 3644 uses NATI00027NATIS). Legacy's
        // live path never filled it (the auto-calc existed only as
        // commented-out v1 controller code); per user decision 2026-12-27 we
        // auto-calc here when the client didn't send one — a client-provided
        // CCF1 always wins (never overwritten).
        if (request.getAmountInfo() != null
                && request.getAmountInfo().getAmount() != null
                && request.getBillerId() != null) {
            final String billerId = request.getBillerId();
            // Audit P1 fix (user-approved 2026-12-29): applicability is
            // defined by the biller's MDM CATEGORY (doc 3566–3568), not by
            // the ID prefix — biller_info.biller_category wins when cached,
            // the legacy STAT/PREP/NATI prefix heuristic stays as the
            // fallback for uncached billers / rows without a category.
            final String mdmCategory = billerInfoOpt.isPresent()
                    ? billerInfoOpt.get().getBillerCategory() : null;
            final String ccf1Category = ccf1CalculationService
                    .resolveMandatoryCategory(mdmCategory, billerId);
            // Fix (2026-12-29, user-approved): the prepaid payment-request
            // builder pins CCF1="0" (legacy byte-compat) and "0" previously
            // counted as client-provided, so meter payments skipped the
            // auto-calc and the CU answered E086 "CCF1 mismatch"
            // (live-reproduced 2026-12-29). For the three MANDATORY
            // categories a "0" can never be accepted by the CU, so it is
            // treated as absent THERE only; every other client value — and
            // every value on non-mandatory billers (e.g. DTH "0") — still
            // wins untouched (client-wins rule preserved).
            final String clientCcf1 = request.getAmountInfo().getCCF1();
            final boolean clientCcf1Usable = clientCcf1 == null || clientCcf1.isEmpty()
                    || ("0".equals(clientCcf1) && ccf1Category != null);
            if (ccf1Category != null && clientCcf1Usable) {
                // The biller's own MDM fees are the only source (doc
                // 3570–3585: fees are per-biller, not uniform). A missing or
                // unparseable <interchangeFeeCCF1> block no longer falls back
                // to the shared example fees — calculateCCF1 throws and the
                // payment stops before the wallet is debited (remediation
                // guide §4/P0; the row was refreshed from the MDM above).
                final String mdmRawXml = billerInfoOpt.isPresent()
                        ? billerInfoOpt.get().getRawResponse() : null;
                final long ccf1 = ccf1CalculationService.calculateCCF1(
                        ccf1Category, request.getAmountInfo().getAmount(),
                        mdmRawXml, billerId);
                request.getAmountInfo().setCCF1(String.valueOf(ccf1));
                log.info("Auto-calculated CCF1: {} paise for amount: {} paise "
                                + "(billerId: {}, category: {})",
                        ccf1, request.getAmountInfo().getAmount(), billerId, ccf1Category);
            }
        }

        // Validate and set remitter info for transactions > ₹50,000
        // (doc lines 996-1004: Remitter Name + PaymentRefId + Payment Account
        // Info + Payment mode mandatory above ₹50k)
        validateAndSetRemitterInfo(request);

        try {
            // requestId: reuse the client's paymentRefId (the fetch requestId
            // for MANDATORY-fetch billers) or generate a fresh 35-char id.
            String requestId = (request.getPaymentRefId() != null && !request.getPaymentRefId().isEmpty())
                    ? request.getPaymentRefId()
                    : requestIdGenerator.generate();

            // P3: doc line 997 — the <paymentRefId> tag is mandatory for ALL
            // transactions; populate it before marshalling when the caller
            // skipped /generate-payment-request (frontend flow unchanged).
            if (request.getPaymentRefId() == null || request.getPaymentRefId().isEmpty()) {
                request.setPaymentRefId(requestId);
            }
            log.info("Using Request ID: {}", requestId);

            final String xmlRequest = convertToXml(request);
            log.info("XML Request created");

            final String encryptedRequest = encryptionService.encrypt(
                    xmlRequest,
                    config.getWorkingKey(),
                    config.getIv());
            log.info("Request encrypted successfully");

            final String url = config.getBaseUrl() + config.getEndpoints().getBillPayment();

            final HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            ResponseEntity<String> response = null;

            // BillAvenue staging intermittently returns an HTML "Access Denied" page.
            // Retry with the SAME requestId: payments are idempotent, so if the first
            // attempt was actually processed BillAvenue answers E204 instead of charging twice.
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                final MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
                formData.add("accessCode", config.getAccessCode());
                formData.add("encRequest", encryptedRequest);
                formData.add("requestId", requestId);
                formData.add("ver", "1.0");
                formData.add("instituteId", config.getInstituteId());

                final HttpEntity<MultiValueMap<String, String>> entity =
                        new HttpEntity<>(formData, headers);

                log.info("Sending POST request to BillAvenue... (attempt {}/{})",
                        attempt, MAX_ATTEMPTS);
                response = restTemplate.postForEntity(url, entity, String.class);

                if (!isBillAvenueAccessDenied(response.getBody())) {
                    break;
                }

                log.warn("BillAvenue returned an HTML 'Access Denied' page (attempt {}/{})",
                        attempt, MAX_ATTEMPTS);
                if (attempt == MAX_ATTEMPTS) {
                    throw new BillAvenueException(
                            "BillAvenue gateway returned an HTML 'Access Denied' page. "
                                    + "Please check the transaction status before retrying.");
                }
                sleepQuietly(700L * attempt);
            }

            final String responseBody = response.getBody();
            if (responseBody == null || responseBody.isEmpty()) {
                throw new BillAvenueException("Empty response received");
            }

            final String encryptedData;
            if (responseBody.trim().startsWith("<")) {
                log.info("Response is XML wrapped, parsing...");
                final BillAvenueApiResponse apiResponse = convertApiResponseFromXml(responseBody);

                if (apiResponse.getSuccess() == null || !apiResponse.getSuccess()) {
                    throw new BillAvenueException("API error: " + apiResponse.getMessage());
                }

                encryptedData = apiResponse.getData();
            } else {
                log.info("Response is direct encrypted data");
                encryptedData = responseBody.trim();
            }

            if (encryptedData == null || encryptedData.isEmpty()) {
                throw new BillAvenueException("No encrypted data in response");
            }

            final String decryptedResponse = encryptionService.decrypt(
                    encryptedData.trim(),
                    config.getWorkingKey(),
                    config.getIv());

            log.info("Response decrypted successfully");
            log.info("Decrypted XML Response:\n{}", decryptedResponse);

            final BillPaymentResponse billPaymentResponse = convertFromXml(decryptedResponse);
            billPaymentResponse.setRequestId(requestId);
            log.info("=== Bill Payment completed. Response Code: {} ===",
                    billPaymentResponse.getResponseCode());

            // Save payment to database (auth-gated, legacy behavior)
            savePaymentToDatabase(request, billPaymentResponse, requestId,
                    xmlRequest, decryptedResponse, billerInfoOpt.orElse(null));

            // Send SMS for successful payment (never fails the response)
            if ("000".equals(billPaymentResponse.getResponseCode())
                    && request.getCustomerInfo() != null) {
                sendPaymentSuccessSms(request, billPaymentResponse, billerInfoOpt.orElse(null));
            }

            return billPaymentResponse;

        } catch (BillAvenueException e) {
            log.error("BillAvenue error in makePayment: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Error in makePayment", e);
            throw new BillAvenueException("Failed to process payment: " + e.getMessage());
        }
    }

    /**
     * Remitter rules — doc lines 996-1004: above ₹50,000 (any payment mode)
     * the transaction must carry Remitter Name, PaymentRefId, Payment Account
     * Info and Payment mode. Legacy port (amount is in paise per doc line
     * 2028, so the threshold divides by 100).
     *
     * @param request request mutated in place
     */
    private void validateAndSetRemitterInfo(final BillPaymentRequest request) {
        if (request.getAmountInfo() == null || request.getAmountInfo().getAmount() == null) {
            return;
        }

        final long amountInPaise = request.getAmountInfo().getAmount();
        final long amountInRupees = amountInPaise / 100;

        // For transactions > ₹50,000, remitter info is mandatory
        if (amountInRupees > 50000) {
            // Set REMITTER_NAME from billerResponse customerName or user
            if (request.getCustomerInfo() != null) {
                if (request.getCustomerInfo().getREMITTER_NAME() == null
                        || request.getCustomerInfo().getREMITTER_NAME().isEmpty()) {
                    final String remitterName = request.getBillerResponse() != null
                            ? request.getBillerResponse().getCustomerName() : "Customer";
                    request.getCustomerInfo().setREMITTER_NAME(remitterName);
                }
            }

            // BBPS expects the remitter account info as a paymentInfo <info> entry
            // named "Payment Account Info". A dedicated <PAYMENT_ACCOUNT_INFO> tag is
            // ignored by BillAvenue and returns E267 for amounts > ₹50,000.
            if (request.getPaymentMethod() != null) {
                if (request.getPaymentInfo() == null) {
                    request.setPaymentInfo(new BillPaymentRequest.PaymentInfo());
                }
                List<BillPaymentRequest.Info> infos = request.getPaymentInfo().getInfo();
                if (infos == null) {
                    infos = new ArrayList<>();
                    request.getPaymentInfo().setInfo(infos);
                }
                final boolean hasPaymentAccountInfo = infos.stream()
                        .anyMatch(i -> "Payment Account Info".equalsIgnoreCase(i.getInfoName()));
                if (!hasPaymentAccountInfo) {
                    final BillPaymentRequest.Info accountInfo = new BillPaymentRequest.Info();
                    accountInfo.setInfoName("Payment Account Info");
                    accountInfo.setInfoValue(getPaymentAccountInfo(request));
                    infos.add(accountInfo);
                }
            }
        }
    }

    private String getPaymentAccountInfo(final BillPaymentRequest request) {
        final String paymentMode = request.getPaymentMethod().getPaymentMode();

        if ("Cash".equalsIgnoreCase(paymentMode)) {
            // BBPS spec: for Cash the Payment Account Info is a remark ("Cash Payment").
            // The PAN required for cash payments > 50k is sent in customerInfo.customerPan.
            return "Cash Payment";
        }

        // For other payment modes, PAYMENT_ACCOUNT_INFO must be provided in request
        // Format examples:
        // Internet Banking: IFSC|AccountNo or txnReferenceId|txnReferenceId
        // Credit Card: Last4Digits|CardIssuer or TokenizedNo|CardIssuer or txnRefId|txnRefId
        // Debit Card: Last4Digits|CardIssuer or TokenizedNo|CardIssuer or txnRefId|txnRefId
        // UPI: VPA (e.g., 9876543210@upi)
        return "Payment";
    }

    private String convertToXml(final BillPaymentRequest request) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillPaymentRequest.class);
            final Marshaller marshaller = context.createMarshaller();
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, false);
            marshaller.setProperty(Marshaller.JAXB_FRAGMENT, true);
            marshaller.setProperty(Marshaller.JAXB_ENCODING, "UTF-8");

            final StringWriter writer = new StringWriter();
            marshaller.marshal(request, writer);
            return writer.toString();
        } catch (Exception e) {
            log.error("Failed to convert request to XML", e);
            throw new RuntimeException("XML conversion failed", e);
        }
    }

    private BillPaymentResponse convertFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillPaymentResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            final StringReader reader = new StringReader(xml);
            return (BillPaymentResponse) unmarshaller.unmarshal(reader);
        } catch (Exception e) {
            log.error("Failed to parse XML response", e);
            throw new RuntimeException("XML parsing failed: " + e.getMessage(), e);
        }
    }

    private BillAvenueApiResponse convertApiResponseFromXml(final String xml) {
        try {
            final JAXBContext context = JAXBContext.newInstance(BillAvenueApiResponse.class);
            final Unmarshaller unmarshaller = context.createUnmarshaller();
            final StringReader reader = new StringReader(xml);
            return (BillAvenueApiResponse) unmarshaller.unmarshal(reader);
        } catch (Exception e) {
            log.error("Failed to parse API response XML", e);
            throw new RuntimeException("API response XML parsing failed: " + e.getMessage(), e);
        }
    }

    /**
     * Detects the HTML "Unauthorized Access Detected" page that BillAvenue
     * staging sometimes returns instead of an encrypted XML payload.
     *
     * @param body raw response body
     * @return true when the body is the access-denied HTML page
     */
    private boolean isBillAvenueAccessDenied(final String body) {
        if (body == null) {
            return false;
        }
        final String trimmed = body.trim();
        if (!trimmed.startsWith("<")) {
            return false;
        }
        final String lower = trimmed.toLowerCase();
        return lower.startsWith("<!doctype html")
                || lower.startsWith("<html")
                || lower.contains("unauthorized access detected");
    }

    private void sleepQuietly(final long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Save payment to database — legacy logic (auth-gated by SecurityContext,
     * billerName from the MDM cache, raw request/response XML columns; all
     * failures logged, never thrown).
     *
     * @param request    payment request
     * @param response   parsed response
     * @param requestId  id used for the call
     * @param rawRequest marshalled outbound XML
     * @param rawResponse decrypted upstream XML
     * @param billerInfo cached biller (may be null)
     */
    private void savePaymentToDatabase(final BillPaymentRequest request,
                                       final BillPaymentResponse response,
                                       final String requestId,
                                       final String rawRequest,
                                       final String rawResponse,
                                       final BillerInfo billerInfo) {
        try {
            final Authentication authentication =
                    SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()) {
                log.warn("No authenticated user found, skipping payment save");
                return;
            }

            final String email = authentication.getName();
            final Optional<User> userOpt = userRepository.findByEmail(email);
            if (userOpt.isEmpty()) {
                log.warn("User not found for email: {}", email);
                return;
            }

            final User user = userOpt.get();

            final BillPayment billPayment = new BillPayment();
            billPayment.setUser(user);
            billPayment.setBillerId(request.getBillerId());
            billPayment.setBillerName(billerInfo != null ? billerInfo.getBillerName() : null);
            billPayment.setResponseCode(response.getResponseCode());
            billPayment.setResponseReason(response.getResponseReason());
            billPayment.setTxnRefId(response.getTxnRefId());
            billPayment.setApprovalRefNumber(response.getApprovalRefNumber());
            billPayment.setTxnRespType(response.getTxnRespType());
            billPayment.setRequestId(requestId);
            billPayment.setCustConvFee(response.getCustConvFee());
            billPayment.setRespAmount(response.getRespAmount());
            billPayment.setRespBillDate(response.getRespBillDate());
            billPayment.setRespBillNumber(response.getRespBillNumber());
            billPayment.setRespCustomerName(response.getRespCustomerName());
            billPayment.setCustomerMobile(request.getCustomerInfo() != null
                    ? request.getCustomerInfo().getCustomerMobile() : null);
            billPayment.setPaymentMode(request.getPaymentMethod() != null
                    ? request.getPaymentMethod().getPaymentMode() : null);
            billPayment.setRawRequest(rawRequest);
            billPayment.setRawResponse(rawResponse);

            // Save input params
            if (request.getInputParams() != null && request.getInputParams().getInput() != null) {
                final List<BillPaymentInputParam> inputParams = new ArrayList<>();
                for (final BillPaymentRequest.Input input : request.getInputParams().getInput()) {
                    final BillPaymentInputParam param = new BillPaymentInputParam();
                    param.setBillPayment(billPayment);
                    param.setParamName(input.getParamName());
                    param.setParamValue(input.getParamValue());
                    inputParams.add(param);
                }
                billPayment.setInputParams(inputParams);
            }

            billPaymentRepository.save(billPayment);
            log.info("Payment saved to database for user: {}, txnRefId: {}",
                    user.getEmail(), response.getTxnRefId());
        } catch (Exception e) {
            log.error("Failed to save payment to database", e);
        }
    }

    /**
     * Fires the success SMS — exact legacy template and fallbacks; all
     * failures swallowed (legacy behavior).
     *
     * @param request    payment request
     * @param response   parsed response (000)
     * @param billerInfo cached biller (may be null)
     */
    private void sendPaymentSuccessSms(final BillPaymentRequest request,
                                       final BillPaymentResponse response,
                                       final BillerInfo billerInfo) {
        try {
            final String customerMobile = request.getCustomerInfo().getCustomerMobile();
            if (customerMobile == null || customerMobile.isEmpty()) {
                return;
            }

            final String amount = "₹" + (Long.parseLong(response.getRespAmount()) / 100);
            final String billerName = billerInfo != null ? billerInfo.getBillerName() : "Bill";
            String consumerNo = "";

            if (request.getInputParams() != null && request.getInputParams().getInput() != null
                    && !request.getInputParams().getInput().isEmpty()) {
                consumerNo = request.getInputParams().getInput().get(0).getParamValue();
            }

            final String txnRefId = response.getTxnRefId();
            final String paymentChannel = request.getPaymentMethod() != null
                    ? request.getPaymentMethod().getPaymentMode() : "Cash";

            smsService.sendPaymentSuccessSms(customerMobile, amount, billerName,
                    consumerNo, txnRefId, paymentChannel);
        } catch (Exception e) {
            log.error("Failed to send payment success SMS", e);
        }
    }
}
