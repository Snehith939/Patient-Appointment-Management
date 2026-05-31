package com.example.patientapp.controller;

import com.example.patientapp.dto.*;
import com.example.patientapp.service.PaymentService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST + HTML controller for all payment operations.
 *
 * ── Order Management ──────────────────────────────────────────────────────────
 * POST   /payments/order/create                   Create a Razorpay order
 * GET    /payments/order/{orderId}                Get order details by Razorpay order ID
 *
 * ── Checkout ──────────────────────────────────────────────────────────────────
 * GET    /payments/checkout/{appointmentId}       Open Razorpay checkout page (HTML)
 *
 * ── Payment Results ───────────────────────────────────────────────────────────
 * POST   /payments/store                          Store successful payment (Razorpay callback)
 * POST   /payments/failed                         Record failed payment (from payment.failed event)  [FIX]
 *
 * ── Refund ────────────────────────────────────────────────────────────────────
 * POST   /payments/refund                         Initiate a Razorpay refund for a PAID payment
 *
 * ── History ───────────────────────────────────────────────────────────────────
 * GET    /payments/history/{patientId}            REST: all payments for a patient
 * GET    /payments/doctor/{doctorId}              REST: all payments for a doctor
 *
 * ── Dashboard HTML Pages (session-protected) ──────────────────────────────────
 * GET    /payments/doctor/{doctorId}/dashboard    Doctor payment dashboard (HTML)
 * GET    /payments/patient/{patientId}/history-page  Patient payment history (HTML)
 */
@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // ── Create Order ──────────────────────────────────────────────────────────

    /**
     * POST /payments/order/create
     * Body: { "appointmentId": 1, "amount": 50000, "currency": "INR" }
     */
    @PostMapping("/order/create")
    public ResponseEntity<PaymentResponse> createOrder(@RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createOrder(request));
    }

    // ── Get Order Details ─────────────────────────────────────────────────────

    /**
     * GET /payments/order/{orderId}
     */
    @GetMapping("/order/{orderId}")
    public ResponseEntity<PaymentResponse> getOrder(@PathVariable String orderId) {
        return ResponseEntity.ok(paymentService.getOrderByOrderId(orderId));
    }

    // ── Checkout Page ─────────────────────────────────────────────────────────

    /**
     * GET /payments/checkout/{appointmentId}
     * Returns a styled HTML checkout page with Razorpay integration.
     * FIXED: payment.failed event now properly recorded in DB.
     */
    @GetMapping(value = "/checkout/{appointmentId}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> checkout(@PathVariable Long appointmentId) {
        return ResponseEntity.ok(paymentService.getCheckoutPage(appointmentId));
    }

    // ── Store Successful Payment ──────────────────────────────────────────────

    /**
     * POST /payments/store
     * Called by the checkout page handler after a successful Razorpay payment.
     */
    @PostMapping("/store")
    public ResponseEntity<PaymentResponse> storePayment(@RequestBody PaymentCallbackRequest request) {
        return ResponseEntity.ok(paymentService.storePayment(request));
    }

    // ── Record Failed Payment (FIX) ───────────────────────────────────────────

    /**
     * POST /payments/failed
     * Body: { "razorpay_order_id": "order_xxx" }
     *
     * Called by the checkout page's payment.failed event listener.
     * This ensures failed payments in Razorpay test/demo mode are recorded in the DB.
     */
    @PostMapping("/failed")
    public ResponseEntity<PaymentResponse> recordFailedPayment(@RequestBody FailedPaymentRequest request) {
        return ResponseEntity.ok(paymentService.recordFailedPayment(request));
    }

    // ── Refund ────────────────────────────────────────────────────────────────

    /**
     * POST /payments/refund
     * Body: { "paymentId": 1 }
     *
     * Initiates a full refund via Razorpay API. Payment must be in PAID status.
     * Updates DB status to REFUNDED on success.
     */
    @PostMapping("/refund")
    public ResponseEntity<RefundResponse> refund(@RequestBody RefundRequest request) {
        return ResponseEntity.ok(paymentService.initiateRefund(request));
    }

    // ── Payment History (REST) ────────────────────────────────────────────────

    /**
     * GET /payments/history/{patientId}
     * Returns all payment records for a patient (JSON), ordered newest first.
     */
    @GetMapping("/history/{patientId}")
    public ResponseEntity<List<PaymentResponse>> getPaymentHistory(@PathVariable Long patientId) {
        return ResponseEntity.ok(paymentService.getPaymentHistory(patientId));
    }

    /**
     * GET /payments/doctor/{doctorId}
     * Returns all payment records for a doctor (JSON), ordered newest first.
     */
    @GetMapping("/doctor/{doctorId}")
    public ResponseEntity<List<PaymentResponse>> getDoctorPayments(@PathVariable Long doctorId) {
        return ResponseEntity.ok(paymentService.getPaymentsByDoctor(doctorId));
    }

    // ── HTML Dashboard Pages (session-protected) ──────────────────────────────

    /**
     * GET /payments/doctor/{doctorId}/dashboard
     * Renders doctor's payment dashboard HTML page.
     * Session-protected: doctor must be logged in via /payments/login.
     */
    @GetMapping(value = "/doctor/{doctorId}/dashboard", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> doctorDashboard(@PathVariable Long doctorId, HttpSession session) {
        return ResponseEntity.ok(paymentService.getDoctorDashboardPage(doctorId, session));
    }

    /**
     * GET /payments/patient/{patientId}/history-page
     * Renders patient's payment history HTML page with refund functionality.
     * Session-protected: patient must be logged in via /payments/login.
     */
    @GetMapping(value = "/patient/{patientId}/history-page", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> patientHistoryPage(@PathVariable Long patientId, HttpSession session) {
        return ResponseEntity.ok(paymentService.getPatientHistoryPage(patientId, session));
    }
}
