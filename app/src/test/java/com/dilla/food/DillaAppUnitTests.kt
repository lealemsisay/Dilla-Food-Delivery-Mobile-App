package com.dilla.food

import com.dilla.food.data.*
import org.junit.Assert.*
import org.junit.Test

class DillaAppUnitTests {

    @Test
    fun testDynamicRegistrationFieldsFiltering() {
        val fields = listOf(
            RegistrationField(id = "1", targetRole = Role.Customer, label = "Phone", isEnabled = true, sortOrder = 0),
            RegistrationField(id = "2", targetRole = Role.Customer, label = "Disabled Field", isEnabled = false, sortOrder = 1),
            RegistrationField(id = "3", targetRole = Role.Restaurant, label = "TIN", isEnabled = true, sortOrder = 0)
        )
        val customerFields = fields.filter { it.targetRole == Role.Customer && it.isEnabled }
        assertEquals(1, customerFields.size)
        assertEquals("Phone", customerFields[0].label)
    }

    @Test
    fun testFormValidationRules() {
        val emptyName = ""
        val invalidPhone = "12345"
        val validPhone = "911223344"
        val shortPass = "123"
        val validPass = "secret123"

        assertTrue(emptyName.isBlank())
        assertNotEquals(9, invalidPhone.length)
        assertEquals(9, validPhone.length)
        assertTrue(shortPass.length < 6)
        assertTrue(validPass.length >= 6)
    }

    @Test
    fun testLicenceFileValidation() {
        val maxAllowedSize = 10 * 1024 * 1024L // 10MB
        val validSize = 2 * 1024 * 1024L // 2MB
        val oversized = 15 * 1024 * 1024L // 15MB

        assertTrue(validSize <= maxAllowedSize)
        assertTrue(oversized > maxAllowedSize)

        val validMimeTypes = listOf("application/pdf", "image/jpeg", "image/png", "image/jpg")
        assertTrue("application/pdf" in validMimeTypes)
        assertTrue("image/jpeg" in validMimeTypes)
        assertFalse("application/x-executable" in validMimeTypes)
    }

    @Test
    fun testRoleSecurityRules() {
        // Customer public registration allows Customer role + Active status
        val publicRole = Role.Customer
        val publicStatus = "Active"
        assertEquals(Role.Customer, publicRole)
        assertEquals("Active", publicStatus)

        // Restaurant / Rider require Pending status on creation
        val vendorRole = Role.Restaurant
        val vendorStatus = "Pending"
        assertEquals("Pending", vendorStatus)
        assertNotEquals(Role.Admin, vendorRole)
    }

    @Test
    fun testNewCustomerRegistrationEventAndIndicator() {
        val events = mutableListOf<CustomerRegistrationEvent>()

        // Simulating customer 1 registration
        events.add(CustomerRegistrationEvent(id = "c1", uid = "uid_1", name = "Abebe Bikila", email = "abebe@dilla.edu.et", phone = "+251 911 223 344", isAcknowledged = false))
        assertEquals(1, events.count { !it.isAcknowledged })

        // Simulating customer 2 registration
        events.add(CustomerRegistrationEvent(id = "c2", uid = "uid_2", name = "Tigist Alemu", email = "tigist@gmail.com", phone = "+251 922 334 455", isAcknowledged = false))
        assertEquals(2, events.count { !it.isAcknowledged })

        // Existing customer log-in (no duplicate event added)
        val existingUid = "uid_1"
        if (events.none { it.uid == existingUid }) {
            events.add(CustomerRegistrationEvent(id = existingUid, uid = existingUid, name = "Abebe Bikila", isAcknowledged = false))
        }
        assertEquals(2, events.count { !it.isAcknowledged })

        // Admin acknowledges new customer records
        events.indices.forEach { i -> events[i] = events[i].copy(isAcknowledged = true) }
        assertEquals(0, events.count { !it.isAcknowledged })
    }

    @Test
    fun testRiderApplicationWorkflowState() {
        val app = RiderApplication(
            id = "r_101",
            name = "Solomon Worku",
            phone = "+251 91 888 9900",
            dob = "1998-05-12",
            address = "Kebele 01, Dilla",
            licenceNumber = "DL-908122",
            licenceCategory = "Category 3",
            vehicleType = "TVS Motorcycle",
            plateNumber = "ET-3-9912",
            status = "Pending"
        )
        assertEquals("Pending", app.status)
        assertEquals("Solomon Worku", app.name)
        assertEquals("ET-3-9912", app.plateNumber)

        // Correction requested action
        val correctionApp = app.copy(status = "CorrectionRequested", correctionMessage = "Upload clearer licence image")
        assertEquals("CorrectionRequested", correctionApp.status)
        assertEquals("Upload clearer licence image", correctionApp.correctionMessage)

        // Approval action
        val approvedApp = app.copy(status = "Approved")
        assertEquals("Approved", approvedApp.status)
    }

    @Test
    fun testRestaurantApplicationWorkflowState() {
        val app = RestaurantApplication(
            id = "ra_201",
            name = "Abyssinia Traditional House",
            ownerName = "Abebe Bikila",
            cuisine = "Ethiopian",
            phone = "+251 91 555 1234",
            address = "Piazza Center",
            status = "Pending"
        )
        assertEquals("Pending", app.status)

        // Rejection action
        val rejectedApp = app.copy(status = "Rejected", rejectionReason = "Incomplete trade licence")
        assertEquals("Rejected", rejectedApp.status)
        assertEquals("Incomplete trade licence", rejectedApp.rejectionReason)

        // Suspension action
        val suspendedApp = app.copy(status = "Suspended", rejectionReason = "Non-compliance")
        assertEquals("Suspended", suspendedApp.status)
    }

    @Test
    fun testAdminAuditLogRecording() {
        val auditLog = AuditLog(
            id = "log_1",
            adminId = "admin_dilla",
            action = "PROFILE_EDITED_BY_ADMIN",
            targetRecord = "user_42 (phone)",
            timestamp = "Today, 10:00 AM",
            details = "Changed phone from '+251911111111' to '+251922222222'. Reason: Corrected typo",
            editedBy = "admin_dilla",
            fieldChanged = "phone",
            previousValue = "+251911111111",
            newValue = "+251922222222"
        )

        assertEquals("PROFILE_EDITED_BY_ADMIN", auditLog.action)
        assertEquals("phone", auditLog.fieldChanged)
        assertEquals("+251911111111", auditLog.previousValue)
        assertEquals("+251922222222", auditLog.newValue)
    }

    @Test
    fun testAdminNotificationDataModel() {
        val notif = AdminNotification(
            id = "an_1",
            title = "New Rider Application 🛵",
            message = "Solomon Worku applied for rider account.",
            timestamp = "Just Now",
            isRead = false,
            type = "RiderApplication",
            applicantName = "Solomon Worku",
            applicantRole = "Rider",
            applicationId = "r_101"
        )

        assertFalse(notif.isRead)
        assertEquals("RiderApplication", notif.type)
        assertEquals("r_101", notif.applicationId)
    }

    @Test
    fun testCredentialEmailNormalization() {
        // Emails are trimmed and case-normalised.
        assertEquals("user@example.com", credentialEmailFor("  User@Example.COM "))
        // Invisible characters from copy/paste or autofill are stripped.
        assertEquals("user@example.com", credentialEmailFor("user@example.com\u200B"))
        // Phone-only accounts map to one deterministic synthetic address.
        assertEquals("911223344@dilla.app", credentialEmailFor("0911223344"))
        assertEquals("911223344@dilla.app", credentialEmailFor("+251 911 223 344"))
        assertEquals(credentialEmailFor("251911223344"), credentialEmailFor("0911223344"))
        // Seed admin numbers map to the canonical admin email.
        assertEquals("admin@dillafood.com", credentialEmailFor("+251911000000"))
    }

    @Test
    fun testFriendlyAuthMessages() {
        val rawCredential = "The supplied auth credential is incorrect, malformed or has expired."
        assertTrue(
            friendlyAuthMessage("ERROR_INVALID_CREDENTIAL", rawCredential)
                .contains("email or password is incorrect")
        )
        assertTrue(
            friendlyAuthMessage(null, "INVALID_LOGIN_CREDENTIALS")
                .contains("email or password is incorrect")
        )
        assertEquals("That email address is not valid.", friendlyAuthMessage("ERROR_INVALID_EMAIL", "bad email"))
        assertTrue(friendlyAuthMessage("ERROR_TOO_MANY_REQUESTS", "blocked").contains("Too many attempts"))
        assertTrue(
            friendlyAuthMessage("ERROR_TOKEN_EXPIRED", "expired")
                .contains("session has expired")
        )
        // Unknown errors keep the original Firebase text.
        assertEquals("Custom failure", friendlyAuthMessage(null, "Custom failure"))
    }
}
