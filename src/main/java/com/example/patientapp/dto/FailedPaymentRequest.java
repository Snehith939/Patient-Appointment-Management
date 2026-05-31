package com.example.patientapp.dto;

import lombok.Data;

/**
 * Request body for POST /payments/failed
 * Called from the checkout page when Razorpay fires the payment.failed event.
 * { "razorpay_order_id": "order_xxx" }
 */
@Data
public class FailedPaymentRequest {
    private String razorpay_order_id;
}
