package com.billstack.controller;

import com.billstack.common.ApiResponse;
import com.billstack.common.exception.BadRequestException;
import com.billstack.dto.CheckoutResponseDto;
import com.billstack.dto.SubscriptionDto;
import com.billstack.entity.Subscription;
import com.billstack.entity.User;
import com.billstack.payment.PaymentService;
import com.billstack.repository.SubscriptionRepository;
import com.billstack.repository.UserRepository;
import com.billstack.security.UserPrincipal;
import com.billstack.service.UsageLimitService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/subscription")
public class SubscriptionController {

    private static final BigDecimal MONTHLY_PRICE_INR = new BigDecimal("99.00");
    private static final BigDecimal YEARLY_PRICE_INR = new BigDecimal("999.00");

    private final SubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;
    private final UsageLimitService usageLimitService;
    private final PaymentService paymentService;
    private final com.billstack.repository.SubscriptionCancellationRepository cancellationRepository;

    public SubscriptionController(
            SubscriptionRepository subscriptionRepository,
            UserRepository userRepository,
            UsageLimitService usageLimitService,
            PaymentService paymentService,
            com.billstack.repository.SubscriptionCancellationRepository cancellationRepository
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
        this.usageLimitService = usageLimitService;
        this.paymentService = paymentService;
        this.cancellationRepository = cancellationRepository;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<SubscriptionDto>> getSubscription(@AuthenticationPrincipal UserPrincipal currentUser) {
        Subscription sub = subscriptionRepository.findByUserId(currentUser.getId()).orElseGet(() -> {
            Subscription s = new Subscription();
            s.setUserId(currentUser.getId());
            s.setPlan("FREE");
            s.setStatus("ACTIVE");
            return s;
        });

        int usageCount = usageLimitService.getCurrentMonthUsage(currentUser.getId());
        int limit = usageLimitService.getMonthlyLimit(currentUser.getId());

        return ResponseEntity.ok(ApiResponse.success(SubscriptionDto.fromEntity(sub, usageCount, limit)));
    }

    @PostMapping("/checkout")
    public ResponseEntity<ApiResponse<CheckoutResponseDto>> createCheckoutOrder(
            @RequestBody(required = false) Map<String, String> body,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        User user = userRepository.findById(currentUser.getId()).orElseThrow();
        String requestedPlan = body != null ? body.getOrDefault("plan", "PRO") : "PRO";
        if (!"PRO".equalsIgnoreCase(requestedPlan)) {
            throw new BadRequestException("Invalid subscription plan requested.");
        }

        String billingCycle = body != null ? body.getOrDefault("billingCycle", "MONTHLY") : "MONTHLY";
        BigDecimal amount;
        if ("YEARLY".equalsIgnoreCase(billingCycle)) {
            amount = YEARLY_PRICE_INR;
        } else if ("MONTHLY".equalsIgnoreCase(billingCycle)) {
            amount = MONTHLY_PRICE_INR;
        } else {
            throw new BadRequestException("Invalid billing cycle. Choose MONTHLY or YEARLY.");
        }

        CheckoutResponseDto checkout = paymentService.createOrder(user, "PRO", amount);
        return ResponseEntity.ok(ApiResponse.success(checkout, "Order created successfully"));
    }

    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<SubscriptionDto>> verifyPayment(
            @RequestBody(required = false) Map<String, String> payload,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        if (payload == null) {
            throw new BadRequestException("Payment verification details are required.");
        }
        String orderId = payload.get("razorpay_order_id");
        String paymentId = payload.get("razorpay_payment_id");
        String signature = payload.get("razorpay_signature");

        if (orderId == null || orderId.isBlank()
                || paymentId == null || paymentId.isBlank()
                || signature == null || signature.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Missing payment verification fields (order ID, payment ID, or signature).",
                    "PAYMENT_VERIFICATION_FAILED"));
        }

        boolean isValid = paymentService.verifyPaymentSignature(orderId, paymentId, signature);
        if (!isValid) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Payment signature verification failed. Subscription was not activated.",
                    "PAYMENT_VERIFICATION_FAILED"));
        }

        User user = userRepository.findById(currentUser.getId()).orElseThrow();
        Subscription activatedSub = paymentService.activateProSubscription(user, orderId, paymentId);

        int usageCount = usageLimitService.getCurrentMonthUsage(currentUser.getId());
        int limit = usageLimitService.getMonthlyLimit(currentUser.getId());

        return ResponseEntity.ok(ApiResponse.success(
                SubscriptionDto.fromEntity(activatedSub, usageCount, limit),
                "Pro Subscription activated successfully!"));
    }

    @PostMapping("/cancel")
    public ResponseEntity<ApiResponse<SubscriptionDto>> cancelSubscription(
            @RequestBody(required = false) com.billstack.dto.CancelSubscriptionRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        Subscription sub = subscriptionRepository.findByUserId(currentUser.getId())
                .orElseThrow(() -> new BadRequestException("No active subscription found."));
        String oldPlan = sub.getPlan();
        sub.setPlan("FREE");
        sub.setStatus("CANCELLED");
        subscriptionRepository.save(sub);

        com.billstack.entity.SubscriptionCancellation cancellation = new com.billstack.entity.SubscriptionCancellation(
                currentUser.getId(),
                request != null && request.getReason() != null ? request.getReason() : "OTHER",
                request != null ? request.getFeedback() : null,
                oldPlan
        );
        cancellationRepository.save(cancellation);

        int usageCount = usageLimitService.getCurrentMonthUsage(currentUser.getId());
        int limit = usageLimitService.getMonthlyLimit(currentUser.getId());

        return ResponseEntity.ok(ApiResponse.success(
                SubscriptionDto.fromEntity(sub, usageCount, limit),
                "Subscription cancelled. You have been placed on the Free tier."));
    }
}
