package com.example.patientapp.dto;

import lombok.Data;

/**
 * Request body for storing/verifying payment after Razorpay checkout.
 *
 * These three fields are sent by Razorpay's checkout.js after successful payment:
 *   razorpay_order_id   -> The order ID we created earlier
 *   razorpay_payment_id -> Razorpay's payment identifier
 *   razorpay_signature  -> HMAC SHA256 signature for verification
 *
 * Example JSON:
 * {
 *   "razorpay_order_id":   "order_xxxxxxxxxxxxxxx",
 *   "razorpay_payment_id": "pay_xxxxxxxxxxxxxxx",
 *   "razorpay_signature":  "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"
 * }
 */
@Data
public class PaymentCallbackRequest {

    private String razorpay_order_id;
    private String razorpay_payment_id;
    private String razorpay_signature;
}
