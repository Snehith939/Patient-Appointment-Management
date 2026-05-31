package com.example.patientapp.dto;

import lombok.Data;

/**
 * Request body for POST /payments/refund
 * { "paymentId": 1 }
 */
@Data
public class RefundRequest {
    private Long paymentId;
}
