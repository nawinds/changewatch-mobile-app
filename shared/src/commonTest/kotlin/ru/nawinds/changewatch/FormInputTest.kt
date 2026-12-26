package ru.nawinds.changewatch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormInputTest {
    private val sheet = "https://docs.google.com/spreadsheets/d/Abcd1234_567/edit"

    @Test
    fun acceptsDefaultAndExplicitSheetIds() {
        assertEquals(SheetLink("Abcd1234_567", 0), sheetLink(sheet))
        assertEquals(SheetLink("Abcd1234_567", 45), sheetLink("$sheet?gid=45#gid=45"))
        assertEquals(SheetLink("Abcd1234_567", 12), sheetLink("$sheet?usp=sharing#gid=12"))
    }

    @Test
    fun rejectsInvalidOrConflictingSheetIds() {
        listOf("?gid=-1", "?gid=9223372036854775808", "?gid=", "?gid=1#gid=2", "#gid=foo").forEach {
            assertNull(sheetLink(sheet + it))
        }
        assertNull(sheetLink(sheet.replace("docs.google.com", "docs.google.com.invalid")))
    }

    @Test
    fun restoresOnlySessionsForTheFixedServer() {
        val credentials = Credentials(Account("account-id", "Demo"), "sample-token")
        val session = Session(credentials, pushInstallationId = "installation-id")
        assertEquals(session, decodeSession(apiJson.encodeToString(Session.serializer(), session)))

        val customServer = session.copy(endpoint = "https://example.test/api/v1")
        assertNull(decodeSession(apiJson.encodeToString(Session.serializer(), customServer)))
    }

    @Test
    fun leavesCommasInColumnHeadersAndRejectsDuplicateColumns() {
        val draft = MonitorDraft(sheet, "Demo", "Student", "Alexandra", " Lab 1, total \n\nLab 2 ")
        assertTrue(draft.errors().isEmpty())
        assertEquals(listOf("Lab 1, total", "Lab 2"), draft.request("source").columns)
        assertTrue(Field.COLUMNS in draft.copy(columns = "A\n A").errors())
    }
}
