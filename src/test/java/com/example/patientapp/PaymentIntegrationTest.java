package com.example.patientapp;

import com.example.patientapp.dto.PaymentResponse;
import com.example.patientapp.model.*;
import com.example.patientapp.repository.AppointmentRepository;
import com.example.patientapp.repository.DoctorRepository;
import com.example.patientapp.repository.PatientRepository;
import com.example.patientapp.repository.PaymentRepository;
import com.example.patientapp.service.PaymentService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class PaymentIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Test
    public void testGetPaymentHistory() {
        // Setup
        Patient patient = new Patient();
        patient.setName("Alice");
        patient.setEmail("alice@test.com");
        patient = patientRepository.save(patient);

        Doctor doctor = new Doctor();
        doctor.setName("Dr. Smith");
        doctor = doctorRepository.save(doctor);

        Appointment appt = new Appointment();
        appt.setPatient(patient);
        appt.setDoctor(doctor);
        appt.setAppointmentDate(LocalDate.now());
        appt.setTimeSlot(LocalTime.of(10, 0));
        appt.setStatus(AppointmentStatus.BOOKED);
        appt = appointmentRepository.save(appt);

        Payment payment = new Payment();
        payment.setAppointment(appt);
        payment.setAmount(50000);
        payment.setCurrency("INR");
        payment.setRazorpayOrderId("order_123");
        payment.setStatus(PaymentStatus.PAID);
        payment.setCreatedAt(LocalDateTime.now());
        paymentRepository.save(payment);

        // Test history
        List<PaymentResponse> history = paymentService.getPaymentHistory(patient.getPatientId());
        Assertions.assertEquals(1, history.size());
        Assertions.assertEquals("order_123", history.get(0).getRazorpayOrderId());
        Assertions.assertEquals(50000, history.get(0).getAmount());
    }

    @Test
    public void testGetCheckoutPageData() {
        // Setup same as above
        Patient patient = new Patient();
        patient.setName("Bob");
        patient.setEmail("bob@test.com");
        patient = patientRepository.save(patient);

        Doctor doctor = new Doctor();
        doctor.setName("Dr. Jones");
        doctor = doctorRepository.save(doctor);

        Appointment appt = new Appointment();
        appt.setPatient(patient);
        appt.setDoctor(doctor);
        appt.setAppointmentDate(LocalDate.now());
        appt.setTimeSlot(LocalTime.of(11, 0));
        appt.setStatus(AppointmentStatus.BOOKED);
        appt = appointmentRepository.save(appt);

        Payment payment = new Payment();
        payment.setAppointment(appt);
        payment.setAmount(75000);
        payment.setCurrency("INR");
        payment.setRazorpayOrderId("order_456");
        payment.setStatus(PaymentStatus.CREATED);
        paymentRepository.save(payment);

        // Test the refactored getCheckoutPage (which now returns PaymentResponse)
        PaymentResponse response = paymentService.getCheckoutPage(appt.getAppointmentId());
        Assertions.assertNotNull(response);
        Assertions.assertEquals("order_456", response.getRazorpayOrderId());
        Assertions.assertEquals(75000, response.getAmount());
    }
}
