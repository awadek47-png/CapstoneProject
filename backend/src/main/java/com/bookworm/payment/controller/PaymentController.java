package com.bookworm.payment.controller;

import com.bookworm.common.PageResponse;
import com.bookworm.payment.dto.PaymentDtos.Payment;
import com.bookworm.payment.dto.PaymentDtos.PaymentRequest;
import com.bookworm.payment.dto.PaymentDtos.Refund;
import com.bookworm.payment.dto.PaymentDtos.RefundRequest;
import com.bookworm.payment.dto.PaymentDtos.Wallet;
import com.bookworm.payment.dto.PaymentDtos.WalletTransaction;
import com.bookworm.payment.service.PaymentService;
import com.bookworm.payment.service.PaymentService.PayResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    /** 201 for a new payment (including a gateway decline), 200 for an idempotent replay. */
    @PostMapping("/orders/{orderId}/payments")
    public ResponseEntity<Payment> pay(@PathVariable long orderId,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @Valid @RequestBody PaymentRequest request) {
        PayResult result = service.pay(orderId, key, request);
        return ResponseEntity.status(result.replay() ? HttpStatus.OK : HttpStatus.CREATED).body(result.payment());
    }

    @GetMapping("/payments/{paymentId}")
    public Payment get(@PathVariable long paymentId) {
        return service.get(paymentId);
    }

    @PostMapping("/payments/{paymentId}/refunds")
    public ResponseEntity<Refund> refund(@PathVariable long paymentId, @Valid @RequestBody RefundRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.refund(paymentId, request));
    }

    @GetMapping("/wallet")
    public Wallet wallet() {
        return service.wallet();
    }

    @GetMapping("/wallet/transactions")
    public PageResponse<WalletTransaction> transactions(@RequestParam(required = false) Integer page,
                                                        @RequestParam(required = false) Integer size) {
        return service.walletTransactions(page, size);
    }
}
