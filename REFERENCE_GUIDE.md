# MediCare Appointment System: Technical Reference Guide 🏥

This document serves as the developer handoff and system design reference for the **Mandatory Payment Module** integrated into the MediCare Appointment System.

---

## 🏗️ Architecture & Payment Flow

The core business requirement is that a patient **must complete payment** via Razorpay before an appointment slot is locked (`BOOKED`). If the patient exits checkout or the payment fails, the slot is released so other patients can book it.

```mermaid
sequenceDiagram
    autonumber
    actor Patient as Patient (Browser)
    participant FE as Frontend Dashboard
    participant BE as Spring Boot API
    participant DB as MySQL Database
    participant RZP as Razorpay Gateway

    Patient->>FE: Select doctor, date & slot
    FE->>BE: POST /api/appointments/book
    BE->>DB: Save Appointment (status = PENDING_PAYMENT)
    BE-->>FE: Return Appointment details
    FE->>BE: POST /payments/order/create
    BE->>RZP: Create Order (amount = consultation fee)
    RZP-->>BE: Return Razorpay Order Object
    BE->>DB: Save Payment (status = PENDING)
    BE-->>FE: Return Order ID, Amount, Key, Appt Details
    FE->>Patient: Launch Razorpay checkout modal
    alt Payment Completed Successfully
        Patient->>RZP: Authorize payment
        RZP-->>FE: Return signature & payment ID
        FE->>BE: POST /payments/store (signature callback)
        BE->>BE: Verify signature & change Payment to PAID
        BE->>DB: Lock Appointment (status = BOOKED)
        BE-->>FE: Return confirmation
        FE->>Patient: Redirect to paymentSuccess.html
    else Payment Cancelled / Failed
        Patient->>FE: Close modal / Payment fails
        FE->>BE: POST /payments/failed (notify failure)
        BE->>DB: Release slot & status = FAILED
        BE-->>FE: Return failure log confirmation
        FE->>Patient: Redirect to paymentFailed.html
    end
```

---

## 💾 State Machine & Lifecycles

### 1. Appointment Lifecycle
Appointments progress through the following states:

```
[Available Slot]
       │
       ▼ (Patient clicks Book)
[PENDING_PAYMENT] ──── (Payment Fails / Cancelled) ────► [FAILED] (Slot Released)
       │
       ▼ (Payment Succeeds)
   [BOOKED] ─────────── (Cancel Appointment) ────────► [CANCELED] (Refund Eligible)
       │
       ▼ (Doctor Consultation)
  [COMPLETED]
```

### 2. Payment Lifecycle
Payments are tracked independently with the following transitions:

```
[PENDING] ───► [PAID] ───► [REFUNDED]
   │
   └─────────► [FAILED]
```

---

## 🔑 REST API Reference

The backend exposes the following endpoints to handle auth, scheduling, booking, and payment processing.

### 1. Core Endpoints

| Method | Endpoint | Description | Payload DTO | Response DTO |
| :--- | :--- | :--- | :--- | :--- |
| **GET** | `/api/doctors` | List all doctors and metadata | *None* | `List<DoctorResponse>` |
| **GET** | `/api/appointments/available-slots` | Fetch free slots for doctor + date | `?doctorId=X&date=YYYY-MM-DD` | `List<String>` |
| **POST** | `/api/appointments/book` | Initiate booking (starts as `PENDING_PAYMENT`) | `BookAppointmentRequest` | `AppointmentResponse` |
| **PUT** | `/api/appointments/{id}/cancel` | Cancel an appointment | *None* | `AppointmentResponse` |

### 2. Payment Specific Endpoints (`/payments`)

| Method | Endpoint | Description | Payload DTO | Response DTO |
| :--- | :--- | :--- | :--- | :--- |
| **GET** | `/payments/config` | Fetch Razorpay Key ID | *None* | `{"key": "rzp_test_xxx"}` |
| **POST** | `/payments/order/create` | Instantiate order in Razorpay | `CreateOrderRequest` | `PaymentResponse` |
| **POST** | `/payments/store` | Verify Razorpay signature & finalize | `PaymentCallbackRequest` | `PaymentResponse` |
| **POST** | `/payments/failed` | Mark appointment & payment as FAILED | `FailedPaymentRequest` | `PaymentResponse` |
| **POST** | `/payments/refund` | Refund a captured PAID payment | `RefundRequest` | `RefundResponse` |
| **GET** | `/payments/history/{patientId}` | Get payment history logs | *None* | `List<PaymentResponse>` |

---

## 🛠️ Codebase Modifications & Layout

The following changes were made to integrate the payment logic securely:

### 1. Backend Changes (Spring Boot)

*   **`src/main/java/com/example/patientapp/model/AppointmentStatus.java`**:
    Added `PENDING_PAYMENT` and `FAILED` states.
*   **`src/main/java/com/example/patientapp/service/AppointmentService.java`**:
    *   Updated `bookAppointment()` to tag new bookings as `PENDING_PAYMENT`.
    *   Updated `getAvailableSlots()` to exclude **only** `BOOKED` or `COMPLETED` slots. This keeps slots in `PENDING_PAYMENT` or `FAILED` visible for booking.
    *   Updated `cancelAppointment()` to allow cancelling `PENDING_PAYMENT` appointments.
*   **`src/main/java/com/example/patientapp/service/PaymentService.java`**:
    *   `storePayment()`: Verifies webhook/callback signature, sets status to `PAID`, and marks the appointment as `BOOKED`.
    *   `recordFailedPayment()`: Logs failure and marks the appointment as `FAILED` to release the slot.
*   **`src/main/java/com/example/patientapp/controller/PaymentController.java`**:
    Exposed `/payments/config` to provide the key ID dynamically to frontend clients.
*   **`src/main/java/com/example/patientapp/config/CorsConfig.java`**:
    Created to allow local static HTML clients to consume resources without encountering CORS restrictions.

### 2. Frontend Files (HTML/CSS/JS)

All user interface files reside in your frontend workspace:

*   **`patientDashboard.html`**: Provides doctor search, date selection, real-time slot fetching, and redirection to checkout.
*   **`paymentCheckout.html`**: Interacts with the Razorpay Web SDK. Handlers listen for successful/failed authorization and forward payloads back to the server.
*   **`paymentSuccess.html`**: Celebratory confirmation page showing transaction IDs.
*   **`paymentFailed.html`**: Explains the failure state and allows retrying.
*   **`paymentHistory.html`**: Renders all invoices, payment dates, status badges, and hosts the **Refund Request** action buttons.
*   **`payment.css`**: Shared stylesheet containing professional styling: variables, gradients, and soft modal overlays matching the theme.

---

## 🚀 Local Setup & Configuration

Follow these steps to deploy and run the system locally:

### 1. Database Setup
Create a MySQL database named `medicare_db` and verify connection parameters:
```sql
CREATE DATABASE medicare_db;
```

### 2. Application Properties Configuration
Create the file `src/main/resources/application.properties` inside the backend resources folder. Use the following setup:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/medicare_db?useSSL=false&serverTimezone=UTC
spring.datasource.username=your_mysql_username
spring.datasource.password=your_mysql_password
spring.jpa.hibernate.ddl-auto=update

# Razorpay Test Credentials
razorpay.key.id=rzp_test_xxxxxx
razorpay.key.secret=yyyyyyy

# Server configuration
server.port=8081
```

> [!WARNING]
> Never commit active credentials (such as your Razorpay Key Secret) to version control. The repository `MediCare-Appointment-System` is pre-configured with placeholder entries inside `application.properties.example` for safety.

### 3. Run the Backend
From the backend root directory, build and launch the application:
```bash
./mvnw clean spring-boot:run
```

### 4. Access the Frontend
Open the static HTML files directly in your web browser. Start the flow by logging in at:
`login.html`

---

## 🧪 Verification & Testing Guide

Use the checklist below to verify features in your development environment:

### Test Case 1: Slot Release on Payment Abandonment
1. Login as a patient and navigate to **Book Appointment**.
2. Select a doctor and date (e.g. June 10, 10:00 AM).
3. Click **Proceed to Payment**. You will be redirected to `paymentCheckout.html`.
4. Close the checkout tab, click cancel, or close the Razorpay modal.
5. Go back to booking for the same doctor and date.
6. **Verification:** The 10:00 AM slot must remain available to other patients, and the database appointment record should display a `FAILED` status.

### Test Case 2: Slot Lock on Successful Payment
1. Select the same 10:00 AM slot and proceed to payment.
2. Complete the Razorpay checkout using successful dummy credentials (Netbanking / Card test mode).
3. The page will redirect to `paymentSuccess.html`.
4. Return to the booking screen for the same doctor and date.
5. **Verification:** The 10:00 AM slot should now be removed from the available slots list, and the database appointment status must show `BOOKED`.

### Test Case 3: Cancel & Refund Flow
1. Open **Payment History** from the Patient Dashboard.
2. Find the payment you just made. Click **Cancel Appointment & Request Refund**.
3. **Verification:**
   * The appointment status transitions to `CANCELED`.
   * The payment record transitions to `REFUNDED`.
   * The 10:00 AM slot appears back in the available slot list.
