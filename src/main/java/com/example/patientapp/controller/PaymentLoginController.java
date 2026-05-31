package com.example.patientapp.controller;

import com.example.patientapp.model.Doctor;
import com.example.patientapp.model.Patient;
import com.example.patientapp.repository.DoctorRepository;
import com.example.patientapp.repository.PatientRepository;
import com.example.patientapp.service.PaymentService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Handles session-based login/logout for the payment dashboard HTML pages.
 *
 * GET  /payments/login           - Show the login page (role selector + email/password)
 * POST /payments/login           - Process login form, set session attributes
 * GET  /payments/logout          - Clear session and redirect to login page
 */
@RestController
@RequestMapping("/payments")
public class PaymentLoginController {

    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final PaymentService paymentService;

    public PaymentLoginController(PatientRepository patientRepository,
                                  DoctorRepository doctorRepository,
                                  PaymentService paymentService) {
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.paymentService = paymentService;
    }

    /**
     * GET /payments/login?role=DOCTOR&redirect=/payments/doctor/3/dashboard
     * Renders the login form HTML page.
     */
    @GetMapping(value = "/login", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> showLoginPage(
            @RequestParam(defaultValue = "DOCTOR") String role,
            @RequestParam(defaultValue = "") String redirect,
            @RequestParam(defaultValue = "") String error) {
        return ResponseEntity.ok(paymentService.getLoginPage(role, redirect, error));
    }

    /**
     * POST /payments/login
     * Processes the login form (form-encoded data from the HTML form).
     * On success: sets session attributes and redirects to the target page.
     * On failure: redirects back to login with error message.
     */
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> processLogin(
            @RequestParam String role,
            @RequestParam String email,
            @RequestParam String password,
            @RequestParam(defaultValue = "") String redirect,
            HttpSession session) {

        try {
            if ("DOCTOR".equalsIgnoreCase(role)) {
                Doctor doctor = doctorRepository.findByEmail(email)
                        .orElseThrow(() -> new RuntimeException("No doctor found with email: " + email));
                if (!doctor.getPassword().equals(password)) {
                    throw new RuntimeException("Incorrect password");
                }
                session.setAttribute("doctorId", doctor.getDoctorId());
                session.setAttribute("role", "DOCTOR");
                session.setAttribute("userName", doctor.getName());

                String target = (redirect != null && !redirect.isBlank())
                        ? redirect
                        : "/payments/doctor/" + doctor.getDoctorId() + "/dashboard";
                return ResponseEntity.status(302)
                        .header("Location", target)
                        .build();

            } else if ("PATIENT".equalsIgnoreCase(role)) {
                Patient patient = patientRepository.findByEmail(email)
                        .orElseThrow(() -> new RuntimeException("No patient found with email: " + email));
                if (!patient.getPassword().equals(password)) {
                    throw new RuntimeException("Incorrect password");
                }
                session.setAttribute("patientId", patient.getPatientId());
                session.setAttribute("role", "PATIENT");
                session.setAttribute("userName", patient.getName());

                String target = (redirect != null && !redirect.isBlank())
                        ? redirect
                        : "/payments/patient/" + patient.getPatientId() + "/history-page";
                return ResponseEntity.status(302)
                        .header("Location", target)
                        .build();

            } else {
                throw new RuntimeException("Invalid role. Must be DOCTOR or PATIENT.");
            }

        } catch (Exception ex) {
            // Redirect back to login with error message
            String encodedError = ex.getMessage().replace(" ", "+");
            return ResponseEntity.status(302)
                    .header("Location", "/payments/login?role=" + role + "&redirect=" + redirect + "&error=" + encodedError)
                    .build();
        }
    }

    /**
     * GET /payments/logout
     * Invalidates the session and redirects to the login page.
     */
    @GetMapping(value = "/logout")
    public ResponseEntity<String> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.status(302)
                .header("Location", "/payments/login")
                .build();
    }
}
