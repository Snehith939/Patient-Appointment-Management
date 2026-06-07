package com.example.patientapp.service;
 
import com.example.patientapp.dto.CreateOrderRequest;
import com.example.patientapp.dto.FailedPaymentRequest;
import com.example.patientapp.dto.PaymentCallbackRequest;
import com.example.patientapp.dto.PaymentResponse;
import com.example.patientapp.dto.RefundRequest;
import com.example.patientapp.dto.RefundResponse;
import com.example.patientapp.model.Appointment;
import com.example.patientapp.model.AppointmentStatus;
import com.example.patientapp.model.Doctor;
import com.example.patientapp.model.Payment;
import com.example.patientapp.model.PaymentStatus;
import com.example.patientapp.repository.AppointmentRepository;
import com.example.patientapp.repository.DoctorRepository;
import com.example.patientapp.repository.PaymentRepository;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import jakarta.servlet.http.HttpSession;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
 
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
 
@Service
public class PaymentService {
 
    private final PaymentRepository paymentRepository;
    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final AppointmentService appointmentService;
    private final RazorpayClient razorpayClient;
 
    @Value("${razorpay.key.id}")
    private String razorpayKeyId;
 
    @Value("${razorpay.key.secret}")
    private String razorpayKeySecret;
 
    public PaymentService(PaymentRepository paymentRepository,
                          AppointmentRepository appointmentRepository,
                          DoctorRepository doctorRepository,
                          AppointmentService appointmentService,
                          RazorpayClient razorpayClient) {
        this.paymentRepository = paymentRepository;
        this.appointmentRepository = appointmentRepository;
        this.doctorRepository = doctorRepository;
        this.appointmentService = appointmentService;
        this.razorpayClient = razorpayClient;
    }
 
    // ─── Create Razorpay Order ────────────────────────────────────────────────
 
    /**
     * Creates a Razorpay order for the given appointment and persists it.
     */
    public PaymentResponse createOrder(CreateOrderRequest req) {
        Appointment appointment = appointmentRepository.findById(req.getAppointmentId())
                .orElseThrow(() -> new RuntimeException("Appointment not found: " + req.getAppointmentId()));
 
        // Check if a payment already exists for this appointment
        paymentRepository.findByAppointment_AppointmentId(req.getAppointmentId())
                .ifPresent(existing -> {
                    throw new RuntimeException("Payment already exists for appointment: " + req.getAppointmentId()
                            + " with order ID: " + existing.getRazorpayOrderId());
                });
 
        String currency = (req.getCurrency() != null && !req.getCurrency().isBlank())
                ? req.getCurrency() : "INR";
 
        try {
            JSONObject orderRequest = new JSONObject();
            orderRequest.put("amount", req.getAmount());       // amount in paise
            orderRequest.put("currency", currency);
            orderRequest.put("receipt", "appt_" + req.getAppointmentId());
 
            Order razorpayOrder = razorpayClient.orders.create(orderRequest);
 
            Payment payment = new Payment();
            payment.setAppointment(appointment);
            payment.setRazorpayOrderId(razorpayOrder.get("id"));
            payment.setAmount(req.getAmount());
            payment.setCurrency(currency);
            payment.setStatus(PaymentStatus.CREATED);
            payment.setCreatedAt(LocalDateTime.now());
            payment.setUpdatedAt(LocalDateTime.now());
 
            return PaymentResponse.from(paymentRepository.save(payment));
 
        } catch (RazorpayException e) {
            throw new RuntimeException("Failed to create Razorpay order: " + e.getMessage());
        }
    }
 
    // ─── Get Order Details ────────────────────────────────────────────────────
 
    public PaymentResponse getOrderByOrderId(String orderId) {
        Payment payment = paymentRepository.findByRazorpayOrderId(orderId)
                .orElseThrow(() -> new RuntimeException("Payment not found for order: " + orderId));
        return PaymentResponse.from(payment);
    }
 
    // ─── Checkout HTML Page ───────────────────────────────────────────────────
 
    /**
     * Returns an HTML page embedding Razorpay checkout.js.
     * FIXED: Added payment.failed event handler so failed payments are recorded in DB.
     */
    public String getCheckoutPage(Long appointmentId) {
        Payment payment = paymentRepository.findByAppointment_AppointmentId(appointmentId)
                .orElseThrow(() -> new RuntimeException(
                        "No payment order found for appointment: " + appointmentId
                                + ". Create an order first via POST /payments/order/create"));
 
        Appointment appointment = payment.getAppointment();

        return "<!DOCTYPE html>\n"
                + "<html lang=\"en\">\n"
                + "<head>\n"
                + "    <meta charset=\"UTF-8\">\n"
                + "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n"
                + "    <title>Payment Checkout - Patient Appointment</title>\n"
                + "    <script src=\"https://checkout.razorpay.com/v1/checkout.js\"></script>\n"
                + "    <style>\n"
                + "        * { margin: 0; padding: 0; box-sizing: border-box; }\n"
                + "        body { font-family: 'Segoe UI', sans-serif; background: linear-gradient(135deg,#0f0c29,#302b63,#24243e); min-height:100vh; display:flex; align-items:center; justify-content:center; color:#fff; }\n"
                + "        .card { background: rgba(255,255,255,0.08); backdrop-filter: blur(20px); border: 1px solid rgba(255,255,255,0.15); border-radius: 20px; padding: 40px; max-width: 420px; width:90%; box-shadow: 0 25px 50px rgba(0,0,0,0.4); }\n"
                + "        h2 { font-size:1.6rem; margin-bottom:20px; background: linear-gradient(90deg,#a78bfa,#60a5fa); -webkit-background-clip:text; -webkit-text-fill-color:transparent; }\n"
                + "        .detail { display:flex; justify-content:space-between; padding:10px 0; border-bottom:1px solid rgba(255,255,255,0.08); font-size:0.95rem; }\n"
                + "        .detail .label { color:#94a3b8; }\n"
                + "        .detail .value { font-weight:600; }\n"
                + "        .amount { font-size:2rem; font-weight:700; color:#34d399; margin:20px 0; text-align:center; }\n"
                + "        .btn { width:100%; padding:14px; border:none; border-radius:12px; background:linear-gradient(135deg,#6366f1,#8b5cf6); color:#fff; font-size:1rem; font-weight:600; cursor:pointer; margin-top:20px; transition:transform 0.2s; }\n"
                + "        .btn:hover { transform:translateY(-2px); }\n"
                + "        .status-msg { text-align:center; padding:20px; border-radius:12px; margin-top:10px; }\n"
                + "        .status-success { background:rgba(52,211,153,0.15); border:1px solid #34d399; color:#34d399; }\n"
                + "        .status-failed { background:rgba(239,68,68,0.15); border:1px solid #ef4444; color:#ef4444; }\n"
                + "    </style>\n"
                + "</head>\n"
                + "<body>\n"
                + "    <div class=\"card\">\n"
                + "        <h2>&#128176; Payment Checkout</h2>\n"
                + "        <div class=\"detail\"><span class=\"label\">Appointment ID</span><span class=\"value\">#" + appointmentId + "</span></div>\n"
                + "        <div class=\"detail\"><span class=\"label\">Patient</span><span class=\"value\">" + appointment.getPatient().getName() + "</span></div>\n"
                + "        <div class=\"detail\"><span class=\"label\">Doctor</span><span class=\"value\">Dr. " + appointment.getDoctor().getName() + "</span></div>\n"
                + "        <div class=\"detail\"><span class=\"label\">Specialization</span><span class=\"value\">" + appointment.getDoctor().getSpecialization() + "</span></div>\n"
                + "        <div class=\"amount\">&#8377;" + String.format("%.2f", payment.getAmount() / 100.0) + "</div>\n"
                + "        <button class=\"btn\" id=\"pay-btn\" onclick=\"openRazorpay()\">Pay Now</button>\n"
                + "        <div id=\"status-msg\"></div>\n"
                + "    </div>\n"
                + "    <script>\n"
                + "        function openRazorpay() {\n"
                + "            document.getElementById('pay-btn').disabled = true;\n"
                + "            document.getElementById('pay-btn').innerText = 'Opening payment...';\n"
                + "            var options = {\n"
                + "                'key': '" + razorpayKeyId + "',\n"
                + "                'amount': '" + payment.getAmount() + "',\n"
                + "                'currency': '" + payment.getCurrency() + "',\n"
                + "                'name': 'Patient Appointment Management',\n"
                + "                'description': 'Appointment #" + appointmentId + "',\n"
                + "                'order_id': '" + payment.getRazorpayOrderId() + "',\n"
                + "                'handler': function (response) {\n"
                + "                    fetch('/payments/store', {\n"
                + "                        method: 'POST',\n"
                + "                        headers: {'Content-Type': 'application/json'},\n"
                + "                        body: JSON.stringify({\n"
                + "                            razorpay_order_id: response.razorpay_order_id,\n"
                + "                            razorpay_payment_id: response.razorpay_payment_id,\n"
                + "                            razorpay_signature: response.razorpay_signature\n"
                + "                        })\n"
                + "                    })\n"
                + "                    .then(res => res.json())\n"
                + "                    .then(data => {\n"
                + "                        document.getElementById('status-msg').className = 'status-msg status-success';\n"
                + "                        document.getElementById('status-msg').innerHTML = '<strong>&#10004; Payment Successful!</strong><br>Payment ID: ' + data.razorpayPaymentId + '<br>Order ID: ' + data.razorpayOrderId + '<br>Status: ' + data.status;\n"
                + "                        document.getElementById('pay-btn').style.display = 'none';\n"
                + "                    })\n"
                + "                    .catch(err => {\n"
                + "                        document.getElementById('status-msg').className = 'status-msg status-failed';\n"
                + "                        document.getElementById('status-msg').innerHTML = '<strong>&#10008; Verification failed</strong><br>' + err;\n"
                + "                        document.getElementById('pay-btn').disabled = false;\n"
                + "                        document.getElementById('pay-btn').innerText = 'Retry Payment';\n"
                + "                    });\n"
                + "                },\n"
                // ── FIXED: payment.failed handler ──────────────────────────────────────
                + "                'modal': {\n"
                + "                    'ondismiss': function() {\n"
                + "                        document.getElementById('pay-btn').disabled = false;\n"
                + "                        document.getElementById('pay-btn').innerText = 'Pay Now';\n"
                + "                        document.getElementById('status-msg').className = 'status-msg status-failed';\n"
                + "                        document.getElementById('status-msg').innerHTML = '&#9888; Payment cancelled. You can try again.';\n"
                + "                    }\n"
                + "                },\n"
                + "                'prefill': {\n"
                + "                    'name': '" + appointment.getPatient().getName() + "',\n"
                + "                    'email': '" + appointment.getPatient().getEmail() + "'\n"
                + "                },\n"
                + "                'theme': { 'color': '#6366f1' }\n"
                + "            };\n"
                + "            var rzp = new Razorpay(options);\n"
                // ── FIXED: payment.failed event — this fires when Razorpay itself declines ──
                + "            rzp.on('payment.failed', function(response) {\n"
                + "                fetch('/payments/failed', {\n"
                + "                    method: 'POST',\n"
                + "                    headers: {'Content-Type': 'application/json'},\n"
                + "                    body: JSON.stringify({ razorpay_order_id: response.error.metadata.order_id })\n"
                + "                }).then(() => {\n"
                + "                    document.getElementById('status-msg').className = 'status-msg status-failed';\n"
                + "                    document.getElementById('status-msg').innerHTML = '<strong>&#10008; Payment Failed</strong><br>Reason: ' + response.error.description + '<br>Error Code: ' + response.error.code;\n"
                + "                    document.getElementById('pay-btn').disabled = false;\n"
                + "                    document.getElementById('pay-btn').innerText = 'Retry Payment';\n"
                + "                });\n"
                + "            });\n"
                + "            rzp.open();\n"
                + "        }\n"
                + "    </script>\n"
                + "</body>\n"
                + "</html>";
    }
 
    // ─── Store & Verify Payment ───────────────────────────────────────────────
 
    /**
     * Verifies the Razorpay payment signature and updates payment status to PAID or FAILED.
     */
    public PaymentResponse storePayment(PaymentCallbackRequest req) {
        Payment payment = paymentRepository.findByRazorpayOrderId(req.getRazorpay_order_id())
                .orElseThrow(() -> new RuntimeException(
                        "Payment not found for order: " + req.getRazorpay_order_id()));
 
        Appointment appointment = payment.getAppointment();
        try {
            JSONObject attributes = new JSONObject();
            attributes.put("razorpay_order_id", req.getRazorpay_order_id());
            attributes.put("razorpay_payment_id", req.getRazorpay_payment_id());
            attributes.put("razorpay_signature", req.getRazorpay_signature());
 
            boolean isValid = Utils.verifyPaymentSignature(attributes, razorpayKeySecret);
 
            if (isValid) {
                // Check if the slot is still available before confirming booking
                List<java.time.LocalTime> availableSlots = appointmentService.getAvailableSlots(
                        appointment.getDoctor().getDoctorId(), appointment.getAppointmentDate());
                if (!availableSlots.contains(appointment.getTimeSlot())) {
                    // Auto-refund payment since slot was taken in the meantime
                    try {
                        JSONObject refundRequest = new JSONObject();
                        razorpayClient.payments.refund(req.getRazorpay_payment_id(), refundRequest);
                    } catch (Exception refundEx) {
                        System.err.println("Auto-refund failed: " + refundEx.getMessage());
                    }
                    payment.setStatus(PaymentStatus.FAILED);
                    payment.setRazorpayPaymentId(req.getRazorpay_payment_id());
                    payment.setRazorpaySignature(req.getRazorpay_signature());
                    payment.setUpdatedAt(LocalDateTime.now());
                    paymentRepository.save(payment);

                    appointment.setStatus(AppointmentStatus.FAILED);
                    appointmentRepository.save(appointment);

                    throw new RuntimeException("This time slot has already been booked and paid for by another patient. A refund has been automatically initiated.");
                }

                payment.setRazorpayPaymentId(req.getRazorpay_payment_id());
                payment.setRazorpaySignature(req.getRazorpay_signature());
                payment.setStatus(PaymentStatus.PAID);

                appointment.setStatus(AppointmentStatus.BOOKED);
                appointmentRepository.save(appointment);
            } else {
                payment.setStatus(PaymentStatus.FAILED);
                appointment.setStatus(AppointmentStatus.FAILED);
                appointmentRepository.save(appointment);
            }
 
        } catch (RazorpayException e) {
            payment.setStatus(PaymentStatus.FAILED);
            appointment.setStatus(AppointmentStatus.FAILED);
            appointmentRepository.save(appointment);
        }
 
        payment.setUpdatedAt(LocalDateTime.now());
        return PaymentResponse.from(paymentRepository.save(payment));
    }
 
    // ─── Record Failed Payment (from checkout page payment.failed event) ──────
 
    /**
     * Called by the checkout page when Razorpay fires the payment.failed event
     * or when the test mode simulates a failed transaction.
     * This is the FIX for failed status not being saved to DB.
     */
    public PaymentResponse recordFailedPayment(FailedPaymentRequest req) {
        Payment payment = paymentRepository.findByRazorpayOrderId(req.getRazorpay_order_id())
                .orElseThrow(() -> new RuntimeException(
                        "Payment not found for order: " + req.getRazorpay_order_id()));
 
        // Only update if it is still in CREATED state (don't overwrite PAID)
        if (payment.getStatus() == PaymentStatus.CREATED) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setUpdatedAt(LocalDateTime.now());
            paymentRepository.save(payment);

            Appointment appointment = payment.getAppointment();
            appointment.setStatus(AppointmentStatus.FAILED);
            appointmentRepository.save(appointment);
        }
        return PaymentResponse.from(payment);
    }
 
    // ─── Refund ───────────────────────────────────────────────────────────────
 
    /**
     * Initiates a full refund for a PAID payment via Razorpay API.
     * Updates payment status to REFUNDED in DB.
     */
    public RefundResponse initiateRefund(RefundRequest req) {
        Payment payment = paymentRepository.findById(req.getPaymentId())
                .orElseThrow(() -> new RuntimeException("Payment not found: " + req.getPaymentId()));
 
        if (payment.getStatus() != PaymentStatus.PAID) {
            throw new RuntimeException("Refund can only be initiated for PAID payments. Current status: " + payment.getStatus());
        }
 
        if (payment.getRazorpayPaymentId() == null || payment.getRazorpayPaymentId().isBlank()) {
            throw new RuntimeException("Cannot refund: Razorpay payment ID is missing.");
        }
 
        try {
            JSONObject refundRequest = new JSONObject();
            refundRequest.put("amount", payment.getAmount()); // full refund in paise
            refundRequest.put("speed", "normal");
            refundRequest.put("notes", new JSONObject().put("reason", "Patient requested refund"));
            refundRequest.put("receipt", "refund_" + payment.getPaymentId());
 
            com.razorpay.Refund razorpayRefund = razorpayClient.payments.refund(
                    payment.getRazorpayPaymentId(), refundRequest);
 
            payment.setStatus(PaymentStatus.REFUNDED);
            payment.setUpdatedAt(LocalDateTime.now());
            paymentRepository.save(payment);
 
            Appointment appointment = payment.getAppointment();
            appointment.setStatus(AppointmentStatus.CANCELED);
            appointmentRepository.save(appointment);

            RefundResponse response = new RefundResponse();
            response.setPaymentId(payment.getPaymentId());
            response.setRazorpayOrderId(payment.getRazorpayOrderId());
            response.setRazorpayPaymentId(payment.getRazorpayPaymentId());
            response.setRefundId(razorpayRefund.get("id"));
            response.setRefundAmount(payment.getAmount());
            response.setStatus("REFUNDED");
            response.setMessage("Refund initiated successfully. Refund ID: " + razorpayRefund.get("id"));
            return response;
 
        } catch (RazorpayException e) {
            throw new RuntimeException("Failed to initiate refund: " + e.getMessage());
        }
    }
 
    // ─── Payment History ──────────────────────────────────────────────────────
 
    /**
     * Returns all payments for a patient, ordered newest first.
     */
    public List<PaymentResponse> getPaymentHistory(Long patientId) {
        return paymentRepository.findByAppointment_Patient_PatientIdOrderByCreatedAtDesc(patientId)
                .stream()
                .map(PaymentResponse::from)
                .collect(Collectors.toList());
    }
 
    /**
     * Returns all payments for a doctor, ordered newest first.
     */
    public List<PaymentResponse> getPaymentsByDoctor(Long doctorId) {
        return paymentRepository.findByAppointment_Doctor_DoctorIdOrderByCreatedAtDesc(doctorId)
                .stream()
                .map(PaymentResponse::from)
                .collect(Collectors.toList());
    }
 
    // ─── Doctor Dashboard HTML Page ───────────────────────────────────────────
 
    /**
     * Returns a fully rendered HTML doctor payment dashboard page.
     * Session-protected: only the logged-in doctor whose doctorId matches can view.
     */
    public String getDoctorDashboardPage(Long doctorId, HttpSession session) {
        Long sessionDoctorId = (Long) session.getAttribute("doctorId");
        if (sessionDoctorId == null || !sessionDoctorId.equals(doctorId)) {
            return buildLoginRedirectHtml("/payments/doctor/" + doctorId + "/dashboard", "doctor");
        }

        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new RuntimeException("Doctor not found: " + doctorId));

        List<Payment> payments = paymentRepository
                .findByAppointment_Doctor_DoctorIdOrderByCreatedAtDesc(doctorId);

        long totalEarnings = payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .mapToLong(Payment::getAmount)
                .sum();

        long paidCount = payments.stream().filter(p -> p.getStatus() == PaymentStatus.PAID).count();
        long failedCount = payments.stream().filter(p -> p.getStatus() == PaymentStatus.FAILED).count();
        long refundedCount = payments.stream().filter(p -> p.getStatus() == PaymentStatus.REFUNDED).count();

        StringBuilder rows = new StringBuilder();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
        for (Payment p : payments) {
            String statusClass = switch (p.getStatus()) {
                case PAID -> "badge-paid";
                case FAILED -> "badge-failed";
                case REFUNDED -> "badge-refunded";
                default -> "badge-created";
            };
            String statusIcon = switch (p.getStatus()) {
                case PAID -> "✅";
                case FAILED -> "❌";
                case REFUNDED -> "↩️";
                default -> "🕐";
            };
            rows.append("<tr>")
                .append("<td><span class=\"patient-name\">").append(escHtml(p.getAppointment().getPatient().getName())).append("</span></td>")
                .append("<td>").append(p.getAppointment().getAppointmentDate() != null ? p.getAppointment().getAppointmentDate().toString() : "—").append("</td>")
                .append("<td>").append(p.getAppointment().getTimeSlot() != null ? p.getAppointment().getTimeSlot().toString() : "—").append("</td>")
                .append("<td class=\"amount-cell\">₹").append(String.format("%.2f", p.getAmount() / 100.0)).append("</td>")
                .append("<td><span class=\"badge ").append(statusClass).append("\">").append(statusIcon).append(" ").append(p.getStatus()).append("</span></td>")
                .append("<td class=\"id-cell\">").append(p.getRazorpayPaymentId() != null ? p.getRazorpayPaymentId() : "—").append("</td>")
                .append("<td>").append(p.getCreatedAt() != null ? p.getCreatedAt().format(fmt) : "—").append("</td>")
                .append("</tr>");
        }

        return "<!DOCTYPE html>\n"
            + "<html lang=\"en\">\n"
            + "<head>\n"
            + "  <meta charset=\"UTF-8\">\n"
            + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
            + "  <title>Doctor Payment Dashboard | " + escHtml(doctor.getName()) + "</title>\n"
            + "  <link href=\"https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700&display=swap\" rel=\"stylesheet\">\n"
            + "  <style>\n"
            + "    *{margin:0;padding:0;box-sizing:border-box}\n"
            + "    body{font-family:'Inter',sans-serif;background:#0a0a14;color:#e2e8f0;min-height:100vh}\n"
            + "    .header{background:linear-gradient(135deg,rgba(99,102,241,0.15),rgba(139,92,246,0.15));border-bottom:1px solid rgba(255,255,255,0.08);padding:20px 40px;display:flex;align-items:center;justify-content:space-between}\n"
            + "    .header-left{display:flex;align-items:center;gap:16px}\n"
            + "    .avatar{width:52px;height:52px;border-radius:50%;background:linear-gradient(135deg,#6366f1,#8b5cf6);display:flex;align-items:center;justify-content:center;font-size:1.3rem;font-weight:700;color:#fff}\n"
            + "    .doctor-info h1{font-size:1.3rem;font-weight:700;color:#fff}\n"
            + "    .doctor-info p{font-size:0.85rem;color:#94a3b8}\n"
            + "    .logout-btn{padding:8px 18px;background:rgba(239,68,68,0.15);border:1px solid rgba(239,68,68,0.4);border-radius:8px;color:#ef4444;font-size:0.85rem;cursor:pointer;text-decoration:none;transition:all 0.2s}\n"
            + "    .logout-btn:hover{background:rgba(239,68,68,0.25)}\n"
            + "    .main{padding:32px 40px}\n"
            + "    .stats-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:20px;margin-bottom:32px}\n"
            + "    .stat-card{background:rgba(255,255,255,0.04);border:1px solid rgba(255,255,255,0.08);border-radius:16px;padding:24px;position:relative;overflow:hidden}\n"
            + "    .stat-card::before{content:'';position:absolute;top:0;left:0;right:0;height:3px}\n"
            + "    .stat-card.earnings::before{background:linear-gradient(90deg,#34d399,#059669)}\n"
            + "    .stat-card.paid::before{background:linear-gradient(90deg,#6366f1,#8b5cf6)}\n"
            + "    .stat-card.failed::before{background:linear-gradient(90deg,#ef4444,#dc2626)}\n"
            + "    .stat-card.refunded::before{background:linear-gradient(90deg,#f59e0b,#d97706)}\n"
            + "    .stat-card .icon{font-size:2rem;margin-bottom:12px}\n"
            + "    .stat-card .value{font-size:1.8rem;font-weight:700;color:#fff}\n"
            + "    .stat-card .label{font-size:0.8rem;color:#64748b;margin-top:4px;text-transform:uppercase;letter-spacing:0.05em}\n"
            + "    .table-section{background:rgba(255,255,255,0.03);border:1px solid rgba(255,255,255,0.08);border-radius:16px;overflow:hidden}\n"
            + "    .table-header{padding:20px 24px;border-bottom:1px solid rgba(255,255,255,0.06);display:flex;align-items:center;justify-content:space-between}\n"
            + "    .table-header h2{font-size:1rem;font-weight:600;color:#fff}\n"
            + "    .filter-btns{display:flex;gap:8px}\n"
            + "    .filter-btn{padding:6px 14px;border-radius:8px;border:1px solid rgba(255,255,255,0.12);background:transparent;color:#94a3b8;font-size:0.8rem;cursor:pointer;transition:all 0.2s}\n"
            + "    .filter-btn.active,.filter-btn:hover{background:rgba(99,102,241,0.2);border-color:#6366f1;color:#a5b4fc}\n"
            + "    table{width:100%;border-collapse:collapse}\n"
            + "    th{padding:14px 20px;text-align:left;font-size:0.75rem;font-weight:600;color:#64748b;text-transform:uppercase;letter-spacing:0.05em;border-bottom:1px solid rgba(255,255,255,0.06)}\n"
            + "    td{padding:16px 20px;font-size:0.9rem;border-bottom:1px solid rgba(255,255,255,0.04)}\n"
            + "    tr:last-child td{border-bottom:none}\n"
            + "    tr:hover td{background:rgba(255,255,255,0.02)}\n"
            + "    .patient-name{font-weight:600;color:#e2e8f0}\n"
            + "    .amount-cell{font-weight:700;color:#34d399;font-size:1rem}\n"
            + "    .id-cell{font-size:0.78rem;color:#64748b;font-family:monospace}\n"
            + "    .badge{padding:5px 12px;border-radius:20px;font-size:0.75rem;font-weight:600;display:inline-flex;align-items:center;gap:4px}\n"
            + "    .badge-paid{background:rgba(52,211,153,0.15);color:#34d399;border:1px solid rgba(52,211,153,0.3)}\n"
            + "    .badge-failed{background:rgba(239,68,68,0.15);color:#ef4444;border:1px solid rgba(239,68,68,0.3)}\n"
            + "    .badge-refunded{background:rgba(245,158,11,0.15);color:#f59e0b;border:1px solid rgba(245,158,11,0.3)}\n"
            + "    .badge-created{background:rgba(148,163,184,0.15);color:#94a3b8;border:1px solid rgba(148,163,184,0.3)}\n"
            + "    .empty-state{padding:60px;text-align:center;color:#64748b}\n"
            + "    .empty-state .icon{font-size:3rem;margin-bottom:12px}\n"
            + "    @media(max-width:768px){.main{padding:20px};table{font-size:0.82rem};th,td{padding:12px 12px}}\n"
            + "  </style>\n"
            + "</head>\n"
            + "<body>\n"
            + "  <div class=\"header\">\n"
            + "    <div class=\"header-left\">\n"
            + "      <div class=\"avatar\">" + escHtml(doctor.getName().substring(0, 1).toUpperCase()) + "</div>\n"
            + "      <div class=\"doctor-info\">\n"
            + "        <h1>Dr. " + escHtml(doctor.getName()) + "</h1>\n"
            + "        <p>" + escHtml(doctor.getSpecialization()) + " &bull; " + escHtml(doctor.getEmail()) + "</p>\n"
            + "      </div>\n"
            + "    </div>\n"
            + "    <a href=\"/payments/logout\" class=\"logout-btn\">&#128275; Logout</a>\n"
            + "  </div>\n"
            + "  <div class=\"main\">\n"
            + "    <div class=\"stats-grid\">\n"
            + "      <div class=\"stat-card earnings\">\n"
            + "        <div class=\"icon\">&#128176;</div>\n"
            + "        <div class=\"value\">&#8377;" + String.format("%.2f", totalEarnings / 100.0) + "</div>\n"
            + "        <div class=\"label\">Total Earnings</div>\n"
            + "      </div>\n"
            + "      <div class=\"stat-card paid\">\n"
            + "        <div class=\"icon\">&#9989;</div>\n"
            + "        <div class=\"value\">" + paidCount + "</div>\n"
            + "        <div class=\"label\">Successful Payments</div>\n"
            + "      </div>\n"
            + "      <div class=\"stat-card failed\">\n"
            + "        <div class=\"icon\">&#10060;</div>\n"
            + "        <div class=\"value\">" + failedCount + "</div>\n"
            + "        <div class=\"label\">Failed Payments</div>\n"
            + "      </div>\n"
            + "      <div class=\"stat-card refunded\">\n"
            + "        <div class=\"icon\">&#8629;</div>\n"
            + "        <div class=\"value\">" + refundedCount + "</div>\n"
            + "        <div class=\"label\">Refunded</div>\n"
            + "      </div>\n"
            + "    </div>\n"
            + "    <div class=\"table-section\">\n"
            + "      <div class=\"table-header\">\n"
            + "        <h2>&#128203; Payment Records</h2>\n"
            + "        <div class=\"filter-btns\">\n"
            + "          <button class=\"filter-btn active\" onclick=\"filterTable('ALL',this)\">All</button>\n"
            + "          <button class=\"filter-btn\" onclick=\"filterTable('PAID',this)\">Paid</button>\n"
            + "          <button class=\"filter-btn\" onclick=\"filterTable('FAILED',this)\">Failed</button>\n"
            + "          <button class=\"filter-btn\" onclick=\"filterTable('REFUNDED',this)\">Refunded</button>\n"
            + "        </div>\n"
            + "      </div>\n"
            + (payments.isEmpty()
                ? "<div class=\"empty-state\"><div class=\"icon\">&#128203;</div><p>No payment records yet.</p></div>"
                : "<table id=\"payTable\"><thead><tr><th>Patient Name</th><th>Appointment Date</th><th>Time Slot</th><th>Amount</th><th>Status</th><th>Payment ID</th><th>Transaction Date</th></tr></thead><tbody>" + rows + "</tbody></table>")
            + "    </div>\n"
            + "  </div>\n"
            + "  <script>\n"
            + "    function filterTable(status, btn) {\n"
            + "      document.querySelectorAll('.filter-btn').forEach(b => b.classList.remove('active'));\n"
            + "      btn.classList.add('active');\n"
            + "      document.querySelectorAll('#payTable tbody tr').forEach(row => {\n"
            + "        var badge = row.querySelector('.badge');\n"
            + "        if (!badge) return;\n"
            + "        row.style.display = (status === 'ALL' || badge.innerText.includes(status)) ? '' : 'none';\n"
            + "      });\n"
            + "    }\n"
            + "  </script>\n"
            + "</body>\n"
            + "</html>";
    }
 
    // ─── Patient Payment History HTML Page ───────────────────────────────────
 
    /**
     * Returns a fully rendered HTML patient payment history page.
     * Session-protected: only the logged-in patient whose patientId matches can view.
     */
    public String getPatientHistoryPage(Long patientId, HttpSession session) {
        Long sessionPatientId = (Long) session.getAttribute("patientId");
        if (sessionPatientId == null || !sessionPatientId.equals(patientId)) {
            return buildLoginRedirectHtml("/payments/patient/" + patientId + "/history-page", "patient");
        }

        String patientName = (String) session.getAttribute("userName");

        List<Payment> payments = paymentRepository
                .findByAppointment_Patient_PatientIdOrderByCreatedAtDesc(patientId);

        long totalSpent = payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .mapToLong(Payment::getAmount)
                .sum();

        long paidCount = payments.stream().filter(p -> p.getStatus() == PaymentStatus.PAID).count();
        long refundedCount = payments.stream().filter(p -> p.getStatus() == PaymentStatus.REFUNDED).count();

        StringBuilder rows = new StringBuilder();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
        for (Payment p : payments) {
            String statusClass = switch (p.getStatus()) {
                case PAID -> "badge-paid";
                case FAILED -> "badge-failed";
                case REFUNDED -> "badge-refunded";
                default -> "badge-created";
            };
            String statusIcon = switch (p.getStatus()) {
                case PAID -> "✅";
                case FAILED -> "❌";
                case REFUNDED -> "↩️";
                default -> "🕐";
            };
            boolean canRefund = p.getStatus() == PaymentStatus.PAID;
            rows.append("<tr id=\"row-").append(p.getPaymentId()).append("\">")
                .append("<td><span class=\"doctor-name\">Dr. ").append(escHtml(p.getAppointment().getDoctor().getName())).append("</span><br><span class=\"spec\">").append(escHtml(p.getAppointment().getDoctor().getSpecialization())).append("</span></td>")
                .append("<td>").append(p.getAppointment().getAppointmentDate() != null ? p.getAppointment().getAppointmentDate().toString() : "—").append("</td>")
                .append("<td class=\"amount-cell\">₹").append(String.format("%.2f", p.getAmount() / 100.0)).append("</td>")
                .append("<td><span class=\"badge ").append(statusClass).append("\" id=\"status-").append(p.getPaymentId()).append("\">").append(statusIcon).append(" ").append(p.getStatus()).append("</span></td>")
                .append("<td class=\"id-cell\">").append(p.getRazorpayOrderId() != null ? p.getRazorpayOrderId() : "—").append("</td>")
                .append("<td>").append(p.getCreatedAt() != null ? p.getCreatedAt().format(fmt) : "—").append("</td>")
                .append("<td>")
                .append(canRefund
                    ? "<button class=\"refund-btn\" id=\"refund-btn-" + p.getPaymentId() + "\" onclick=\"initiateRefund(" + p.getPaymentId() + ")\">&#8629; Refund</button>"
                    : "<span style=\"color:#475569;font-size:0.8rem\">—</span>")
                .append("</td>")
                .append("</tr>");
        }

        return "<!DOCTYPE html>\n"
            + "<html lang=\"en\">\n"
            + "<head>\n"
            + "  <meta charset=\"UTF-8\">\n"
            + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
            + "  <title>My Payment History | Patient Portal</title>\n"
            + "  <link href=\"https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700&display=swap\" rel=\"stylesheet\">\n"
            + "  <style>\n"
            + "    *{margin:0;padding:0;box-sizing:border-box}\n"
            + "    body{font-family:'Inter',sans-serif;background:#0a0a14;color:#e2e8f0;min-height:100vh}\n"
            + "    .header{background:linear-gradient(135deg,rgba(16,185,129,0.12),rgba(6,182,212,0.12));border-bottom:1px solid rgba(255,255,255,0.08);padding:20px 40px;display:flex;align-items:center;justify-content:space-between}\n"
            + "    .header-left{display:flex;align-items:center;gap:16px}\n"
            + "    .avatar{width:52px;height:52px;border-radius:50%;background:linear-gradient(135deg,#10b981,#06b6d4);display:flex;align-items:center;justify-content:center;font-size:1.3rem;font-weight:700;color:#fff}\n"
            + "    .patient-info h1{font-size:1.3rem;font-weight:700;color:#fff}\n"
            + "    .patient-info p{font-size:0.85rem;color:#94a3b8}\n"
            + "    .logout-btn{padding:8px 18px;background:rgba(239,68,68,0.15);border:1px solid rgba(239,68,68,0.4);border-radius:8px;color:#ef4444;font-size:0.85rem;cursor:pointer;text-decoration:none;transition:all 0.2s}\n"
            + "    .logout-btn:hover{background:rgba(239,68,68,0.25)}\n"
            + "    .main{padding:32px 40px}\n"
            + "    .stats-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:20px;margin-bottom:32px}\n"
            + "    .stat-card{background:rgba(255,255,255,0.04);border:1px solid rgba(255,255,255,0.08);border-radius:16px;padding:24px;position:relative;overflow:hidden}\n"
            + "    .stat-card::before{content:'';position:absolute;top:0;left:0;right:0;height:3px}\n"
            + "    .stat-card.spent::before{background:linear-gradient(90deg,#10b981,#06b6d4)}\n"
            + "    .stat-card.paid::before{background:linear-gradient(90deg,#6366f1,#8b5cf6)}\n"
            + "    .stat-card.refunded::before{background:linear-gradient(90deg,#f59e0b,#d97706)}\n"
            + "    .stat-card .icon{font-size:2rem;margin-bottom:12px}\n"
            + "    .stat-card .value{font-size:1.8rem;font-weight:700;color:#fff}\n"
            + "    .stat-card .label{font-size:0.8rem;color:#64748b;margin-top:4px;text-transform:uppercase;letter-spacing:0.05em}\n"
            + "    .table-section{background:rgba(255,255,255,0.03);border:1px solid rgba(255,255,255,0.08);border-radius:16px;overflow:hidden}\n"
            + "    .table-header{padding:20px 24px;border-bottom:1px solid rgba(255,255,255,0.06);display:flex;align-items:center;justify-content:space-between}\n"
            + "    .table-header h2{font-size:1rem;font-weight:600;color:#fff}\n"
            + "    table{width:100%;border-collapse:collapse}\n"
            + "    th{padding:14px 20px;text-align:left;font-size:0.75rem;font-weight:600;color:#64748b;text-transform:uppercase;letter-spacing:0.05em;border-bottom:1px solid rgba(255,255,255,0.06)}\n"
            + "    td{padding:16px 20px;font-size:0.9rem;border-bottom:1px solid rgba(255,255,255,0.04);vertical-align:middle}\n"
            + "    tr:last-child td{border-bottom:none}\n"
            + "    tr:hover td{background:rgba(255,255,255,0.02)}\n"
            + "    .doctor-name{font-weight:600;color:#e2e8f0}\n"
            + "    .spec{font-size:0.78rem;color:#64748b;margin-top:2px}\n"
            + "    .amount-cell{font-weight:700;color:#10b981;font-size:1rem}\n"
            + "    .id-cell{font-size:0.78rem;color:#64748b;font-family:monospace;max-width:160px;overflow:hidden;text-overflow:ellipsis}\n"
            + "    .badge{padding:5px 12px;border-radius:20px;font-size:0.75rem;font-weight:600;display:inline-flex;align-items:center;gap:4px}\n"
            + "    .badge-paid{background:rgba(52,211,153,0.15);color:#34d399;border:1px solid rgba(52,211,153,0.3)}\n"
            + "    .badge-failed{background:rgba(239,68,68,0.15);color:#ef4444;border:1px solid rgba(239,68,68,0.3)}\n"
            + "    .badge-refunded{background:rgba(245,158,11,0.15);color:#f59e0b;border:1px solid rgba(245,158,11,0.3)}\n"
            + "    .badge-created{background:rgba(148,163,184,0.15);color:#94a3b8;border:1px solid rgba(148,163,184,0.3)}\n"
            + "    .refund-btn{padding:7px 16px;border:1px solid rgba(245,158,11,0.5);background:rgba(245,158,11,0.1);color:#f59e0b;border-radius:8px;font-size:0.82rem;font-weight:600;cursor:pointer;transition:all 0.2s}\n"
            + "    .refund-btn:hover{background:rgba(245,158,11,0.2);transform:scale(1.04)}\n"
            + "    .refund-btn:disabled{opacity:0.5;cursor:not-allowed;transform:none}\n"
            + "    .toast{position:fixed;bottom:30px;right:30px;padding:14px 22px;border-radius:12px;font-size:0.9rem;font-weight:500;z-index:1000;opacity:0;transform:translateY(20px);transition:all 0.35s}\n"
            + "    .toast.show{opacity:1;transform:translateY(0)}\n"
            + "    .toast.success{background:#064e3b;border:1px solid #34d399;color:#34d399}\n"
            + "    .toast.error{background:#450a0a;border:1px solid #ef4444;color:#ef4444}\n"
            + "    .empty-state{padding:60px;text-align:center;color:#64748b}\n"
            + "    @media(max-width:768px){.main{padding:20px};th,td{padding:12px 10px};table{font-size:0.82rem}}\n"
            + "  </style>\n"
            + "</head>\n"
            + "<body>\n"
            + "  <div class=\"header\">\n"
            + "    <div class=\"header-left\">\n"
            + "      <div class=\"avatar\">" + (patientName != null ? escHtml(patientName.substring(0, 1).toUpperCase()) : "P") + "</div>\n"
            + "      <div class=\"patient-info\">\n"
            + "        <h1>" + escHtml(patientName != null ? patientName : "Patient") + "</h1>\n"
            + "        <p>My Payment History</p>\n"
            + "      </div>\n"
            + "    </div>\n"
            + "    <a href=\"/payments/logout\" class=\"logout-btn\">&#128275; Logout</a>\n"
            + "  </div>\n"
            + "  <div class=\"main\">\n"
            + "    <div class=\"stats-grid\">\n"
            + "      <div class=\"stat-card spent\">\n"
            + "        <div class=\"icon\">&#128176;</div>\n"
            + "        <div class=\"value\">&#8377;" + String.format("%.2f", totalSpent / 100.0) + "</div>\n"
            + "        <div class=\"label\">Total Spent</div>\n"
            + "      </div>\n"
            + "      <div class=\"stat-card paid\">\n"
            + "        <div class=\"icon\">&#9989;</div>\n"
            + "        <div class=\"value\">" + paidCount + "</div>\n"
            + "        <div class=\"label\">Successful Payments</div>\n"
            + "      </div>\n"
            + "      <div class=\"stat-card refunded\">\n"
            + "        <div class=\"icon\">&#8629;</div>\n"
            + "        <div class=\"value\">" + refundedCount + "</div>\n"
            + "        <div class=\"label\">Refunded</div>\n"
            + "      </div>\n"
            + "    </div>\n"
            + "    <div class=\"table-section\">\n"
            + "      <div class=\"table-header\">\n"
            + "        <h2>&#128203; My Appointments &amp; Payments</h2>\n"
            + "      </div>\n"
            + (payments.isEmpty()
                ? "<div class=\"empty-state\"><div class=\"icon\">&#128203;</div><p>No payment records yet.</p></div>"
                : "<table><thead><tr><th>Doctor</th><th>Appointment Date</th><th>Amount</th><th>Status</th><th>Order ID</th><th>Payment Date</th><th>Action</th></tr></thead><tbody>" + rows + "</tbody></table>")
            + "    </div>\n"
            + "  </div>\n"
            + "  <div id=\"toast\" class=\"toast\"></div>\n"
            + "  <script>\n"
            + "    function showToast(msg, type) {\n"
            + "      var t = document.getElementById('toast');\n"
            + "      t.className = 'toast ' + type + ' show';\n"
            + "      t.innerText = msg;\n"
            + "      setTimeout(() => t.classList.remove('show'), 3500);\n"
            + "    }\n"
            + "    function initiateRefund(paymentId) {\n"
            + "      var btn = document.getElementById('refund-btn-' + paymentId);\n"
            + "      if (!confirm('Are you sure you want to refund this payment? This action cannot be undone.')) return;\n"
            + "      btn.disabled = true;\n"
            + "      btn.innerText = '⏳ Processing...';\n"
            + "      fetch('/payments/refund', {\n"
            + "        method: 'POST',\n"
            + "        headers: {'Content-Type': 'application/json'},\n"
            + "        body: JSON.stringify({ paymentId: paymentId })\n"
            + "      })\n"
            + "      .then(res => {\n"
            + "        if (!res.ok) return res.text().then(t => { throw new Error(t); });\n"
            + "        return res.json();\n"
            + "      })\n"
            + "      .then(data => {\n"
            + "        var badge = document.getElementById('status-' + paymentId);\n"
            + "        if (badge) { badge.className='badge badge-refunded'; badge.innerText='↩️ REFUNDED'; }\n"
            + "        btn.style.display = 'none';\n"
            + "        showToast('✅ Refund successful! Refund ID: ' + data.refundId, 'success');\n"
            + "      })\n"
            + "      .catch(err => {\n"
            + "        btn.disabled = false;\n"
            + "        btn.innerText = '↩ Refund';\n"
            + "        showToast('❌ Refund failed: ' + err.message, 'error');\n"
            + "      });\n"
            + "    }\n"
            + "  </script>\n"
            + "</body>\n"
            + "</html>";
    }

    // ─── Login Page HTML ──────────────────────────────────────────────────────

    /**
     * Returns the login page HTML for payment dashboard access.
     * Supports both DOCTOR and PATIENT roles.
     */
    public String getLoginPage(String role, String redirect, String error) {
        String title = "DOCTOR".equalsIgnoreCase(role) ? "Doctor Payment Dashboard Login" : "Patient Payment History Login";
        String accentColor = "DOCTOR".equalsIgnoreCase(role) ? "#6366f1" : "#10b981";
        String gradientFrom = "DOCTOR".equalsIgnoreCase(role) ? "rgba(99,102,241,0.15)" : "rgba(16,185,129,0.12)";
        String icon = "DOCTOR".equalsIgnoreCase(role) ? "🩺" : "🏥";

        String errorHtml = (error != null && !error.isBlank())
                ? "<div class=\"error-msg\">❌ " + escHtml(error) + "</div>"
                : "";

        return "<!DOCTYPE html>\n"
            + "<html lang=\"en\">\n"
            + "<head>\n"
            + "  <meta charset=\"UTF-8\">\n"
            + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
            + "  <title>" + title + "</title>\n"
            + "  <link href=\"https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700&display=swap\" rel=\"stylesheet\">\n"
            + "  <style>\n"
            + "    *{margin:0;padding:0;box-sizing:border-box}\n"
            + "    body{font-family:'Inter',sans-serif;background:#0a0a14;color:#e2e8f0;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px}\n"
            + "    .login-card{background:rgba(255,255,255,0.05);backdrop-filter:blur(20px);border:1px solid rgba(255,255,255,0.1);border-radius:24px;padding:48px 40px;width:100%;max-width:420px;box-shadow:0 30px 60px rgba(0,0,0,0.5)}\n"
            + "    .icon-wrap{text-align:center;font-size:3rem;margin-bottom:16px}\n"
            + "    h1{text-align:center;font-size:1.5rem;font-weight:700;color:#fff;margin-bottom:6px}\n"
            + "    .subtitle{text-align:center;font-size:0.88rem;color:#64748b;margin-bottom:32px}\n"
            + "    .form-group{margin-bottom:20px}\n"
            + "    label{display:block;font-size:0.82rem;font-weight:600;color:#94a3b8;margin-bottom:7px;text-transform:uppercase;letter-spacing:0.04em}\n"
            + "    input,select{width:100%;padding:13px 16px;background:rgba(255,255,255,0.06);border:1px solid rgba(255,255,255,0.12);border-radius:10px;color:#e2e8f0;font-size:0.95rem;font-family:inherit;outline:none;transition:border-color 0.2s}\n"
            + "    input:focus,select:focus{border-color:" + accentColor + ";background:rgba(255,255,255,0.08)}\n"
            + "    select option{background:#1e1e2e;color:#e2e8f0}\n"
            + "    .submit-btn{width:100%;padding:14px;background:linear-gradient(135deg," + accentColor + "," + accentColor + "cc);border:none;border-radius:12px;color:#fff;font-size:1rem;font-weight:600;cursor:pointer;margin-top:8px;transition:all 0.2s;font-family:inherit}\n"
            + "    .submit-btn:hover{transform:translateY(-2px);box-shadow:0 8px 25px " + accentColor + "40}\n"
            + "    .error-msg{background:rgba(239,68,68,0.12);border:1px solid rgba(239,68,68,0.3);color:#ef4444;padding:12px 16px;border-radius:10px;font-size:0.88rem;margin-bottom:20px}\n"
            + "    .role-switch{text-align:center;margin-top:20px;font-size:0.85rem;color:#64748b}\n"
            + "    .role-switch a{color:" + accentColor + ";text-decoration:none;font-weight:600}\n"
            + "  </style>\n"
            + "</head>\n"
            + "<body>\n"
            + "  <div class=\"login-card\">\n"
            + "    <div class=\"icon-wrap\">" + icon + "</div>\n"
            + "    <h1>" + title + "</h1>\n"
            + "    <p class=\"subtitle\">Enter your credentials to access the payment portal</p>\n"
            + errorHtml
            + "    <form action=\"/payments/login\" method=\"POST\">\n"
            + "      <input type=\"hidden\" name=\"redirect\" value=\"" + escHtml(redirect != null ? redirect : "") + "\">\n"
            + "      <div class=\"form-group\">\n"
            + "        <label>Role</label>\n"
            + "        <select name=\"role\" id=\"roleSelect\" onchange=\"syncRole()\">\n"
            + "          <option value=\"DOCTOR\"" + ("DOCTOR".equalsIgnoreCase(role) ? " selected" : "") + ">Doctor</option>\n"
            + "          <option value=\"PATIENT\"" + ("PATIENT".equalsIgnoreCase(role) ? " selected" : "") + ">Patient</option>\n"
            + "        </select>\n"
            + "      </div>\n"
            + "      <div class=\"form-group\">\n"
            + "        <label>Email Address</label>\n"
            + "        <input type=\"email\" name=\"email\" placeholder=\"your@email.com\" required>\n"
            + "      </div>\n"
            + "      <div class=\"form-group\">\n"
            + "        <label>Password</label>\n"
            + "        <input type=\"password\" name=\"password\" placeholder=\"••••••••\" required>\n"
            + "      </div>\n"
            + "      <button class=\"submit-btn\" type=\"submit\">Login &#8594;</button>\n"
            + "    </form>\n"
            + "    <div class=\"role-switch\">\n"
            + "      Switch to: "
            + ("DOCTOR".equalsIgnoreCase(role)
                ? "<a href=\"/payments/login?role=PATIENT&redirect=" + escHtml(redirect != null ? redirect : "") + "\">Patient Portal</a>"
                : "<a href=\"/payments/login?role=DOCTOR&redirect=" + escHtml(redirect != null ? redirect : "") + "\">Doctor Portal</a>")
            + "    </div>\n"
            + "  </div>\n"
            + "</body>\n"
            + "</html>";
    }

    // ─── Private Helpers ──────────────────────────────────────────────────────

    private String buildLoginRedirectHtml(String redirectUrl, String role) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\">"
                + "<meta http-equiv=\"refresh\" content=\"0;url=/payments/login?role=" + role + "&redirect=" + redirectUrl + "\">"
                + "</head><body>Redirecting to login...</body></html>";
    }

    private String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}