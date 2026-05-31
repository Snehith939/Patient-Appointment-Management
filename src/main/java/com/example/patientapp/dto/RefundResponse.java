package com.example.patientapp.dto;

import lombok.Data;

/**
 * Response DTO for refund operations.
 */
@Data
public class RefundResponse {
    private Long paymentId;
    private String razorpayOrderId;
    private String razorpayPaymentId;
    private String refundId;
    private Integer refundAmount;
    private String status;
    private String message;
}
