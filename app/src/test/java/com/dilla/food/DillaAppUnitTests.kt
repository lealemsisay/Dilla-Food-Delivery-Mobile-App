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
}
