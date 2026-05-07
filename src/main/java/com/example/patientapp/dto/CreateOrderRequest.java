package com.example.patientapp.dto;

import lombok.Data;

/**
 * Request body for creating a Razorpay order.
 *
 * Example JSON:
 * {
 *   "appointmentId": 1,
 *   "amount": 50000,
 *   "currency": "INR"
 * }
 *
 * amount is in paise (₹500 = 50000).
 * currency defaults to "INR" if not provided.
 */
@Data
public class CreateOrderRequest {

    private Long appointmentId;
    private Integer amount;
    private String currency;
}
