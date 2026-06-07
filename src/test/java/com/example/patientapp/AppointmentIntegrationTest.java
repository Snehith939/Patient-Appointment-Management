package com.example.patientapp;

import com.example.patientapp.dto.AppointmentResponse;
import com.example.patientapp.dto.BookAppointmentRequest;
import com.example.patientapp.model.AppointmentStatus;
import com.example.patientapp.model.Doctor;
import com.example.patientapp.model.Patient;
import com.example.patientapp.repository.DoctorRepository;
import com.example.patientapp.repository.PatientRepository;
import com.example.patientapp.service.AppointmentService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class AppointmentIntegrationTest {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Test
    public void testBookAppointmentAndCheckAvailability() {
        // 1. Setup - Create a patient and a doctor
        Patient patient = new Patient();
        patient.setName("Test Patient");
        patient.setEmail("test@patient.com");
        patient.setPassword("pass");
        patient = patientRepository.save(patient);

        Doctor doctor = new Doctor();
        doctor.setName("Test Doctor");
        doctor.setSpecialization("General");
        doctor.setEmail("test@doctor.com");
        doctor.setAvailability("{\"startTime\":\"09:00\",\"endTime\":\"10:00\"}");
        doctor = doctorRepository.save(doctor);

        // 2. Check available slots initially
        LocalDate date = LocalDate.now().plusDays(1);
        List<LocalTime> availableSlots = appointmentService.getAvailableSlots(doctor.getDoctorId(), date);
        Assertions.assertEquals(4, availableSlots.size()); // 09:00, 09:15, 09:30, 09:45

        // 3. Book a slot
        BookAppointmentRequest request = new BookAppointmentRequest();
        request.setPatientId(patient.getPatientId());
        request.setDoctorId(doctor.getDoctorId());
        request.setAppointmentDate(date);
        request.setTimeSlot(LocalTime.of(9, 0));

        AppointmentResponse response = appointmentService.bookAppointment(request);
        Assertions.assertNotNull(response.getAppointmentId());
        // After booking (before payment), status is PENDING_PAYMENT — not BOOKED yet
        Assertions.assertEquals(AppointmentStatus.PENDING_PAYMENT, response.getStatus());

        // 4. Check available slots after booking (payment pending):
        //    The slot should STILL be visible because PENDING_PAYMENT does not lock the slot.
        //    Only BOOKED and COMPLETED appointments remove slots from availability.
        availableSlots = appointmentService.getAvailableSlots(doctor.getDoctorId(), date);
        Assertions.assertEquals(4, availableSlots.size());
        Assertions.assertTrue(availableSlots.contains(LocalTime.of(9, 0)),
                "Slot should remain available until payment is confirmed (BOOKED)");
    }
}
