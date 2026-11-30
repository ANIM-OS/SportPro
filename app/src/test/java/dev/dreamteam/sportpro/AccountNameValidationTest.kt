package dev.dreamteam.sportpro

import dev.dreamteam.sportpro.ui.auth.validateAccountName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountNameValidationTest {
    @Test fun nameAndSurnameAreRequired() {
        assertEquals("Ingresa tu nombre", validateAccountName("  ", "Rojas"))
        assertEquals("Ingresa tu apellido", validateAccountName("Alex", "  "))
    }

    @Test fun limitsMatchFirestoreRules() {
        assertNull(validateAccountName("A".repeat(100), "R".repeat(100)))
        assertEquals(
            "El nombre y el apellido deben tener como máximo 100 caracteres",
            validateAccountName("A".repeat(101), "Rojas")
        )
    }
}
