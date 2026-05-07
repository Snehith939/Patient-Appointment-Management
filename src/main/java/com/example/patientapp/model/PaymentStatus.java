package com.example.patientapp.model;

/**
 * Represents the lifecycle state of a payment.
 * Stored as a STRING in the database (not a number) so it's human-readable.
 */
public enum PaymentStatus {
    CREATED,
    PAID,
    FAILED
}
