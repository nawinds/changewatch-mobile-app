package ru.nawinds.changewatch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class PasswordLoginTest {
    @Test
    fun validatesTheSameLoginAndPasswordLimitsAsTheServer() {
        assertTrue(passwordFormErrors(" Student_1 ", "🙂".repeat(15), "Demo").isEmpty())
        assertEquals(
            setOf(Field.LOGIN, Field.PASSWORD, Field.ACCOUNT_NAME),
            passwordFormErrors("person@example.org", "🙂".repeat(14), " ").keys,
        )
        assertEquals(setOf(Field.PASSWORD), passwordFormErrors("student", "a".repeat(129)).keys)
    }

    @Test
    fun legacySessionCanLinkAPasswordAndExpiredSessionsAreRejected() {
        val now = Instant.parse("2026-12-26T09:00:00Z")
        val legacy = """{"endpoint":"$apiEndpoint","credentials":{"account":{"id":"id","name":"Demo"},"token":"old"}}"""
        assertTrue(assertNotNull(decodeSession(legacy, now)).canEnablePassword)

        val active = Session(
            Credentials(Account("id", "Demo"), "session-token", "2026-12-26T09:00:01Z"),
            login = "student",
        )
        val stored = apiJson.encodeToString(Session.serializer(), active)
        assertFalse(assertNotNull(decodeSession(stored, now)).canEnablePassword)
        assertNull(decodeSession(stored, Instant.parse("2026-12-26T09:00:01Z")))
    }
}
