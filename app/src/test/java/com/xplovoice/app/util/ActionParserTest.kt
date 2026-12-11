package com.xplovoice.app.util

import com.google.gson.Gson
import com.xplovoice.app.model.VoiceAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionParserTest {
    private val gson = Gson()

    @Test
    fun reminderWithoutTimeAsksInsteadOfInventingOne() {
        val action = ActionParser.parse("""{"action":"remind","message":"Call the office"}""", gson)

        assertTrue(action is VoiceAction.Unclear)
    }

    @Test
    fun scheduledCallWithoutTimeAsksInsteadOfInventingOne() {
        val action = ActionParser.parse("""{"action":"schedule_call","contact_name":"Ali"}""", gson)

        assertTrue(action is VoiceAction.Unclear)
    }

    @Test
    fun phoneNumberCallIsValidatedAndPreserved() {
        val action = ActionParser.parse("""{"action":"call","phone_number":"+1 (415) 555-0100"}""", gson)

        assertEquals(VoiceAction.Call("Phone number", "+1 (415) 555-0100"), action)
    }

    @Test
    fun unsupportedLegacyActionsDoNotBecomeExecutableActions() {
        val action = ActionParser.parse("""{"action":"post_video","app_label":"Facebook"}""", gson)

        assertTrue(action is VoiceAction.Unclear)
    }

    @Test
    fun localSearchWorksWithoutAnAiProvider() {
        assertEquals(VoiceAction.Search("xplosole.com"), OfflineCommandParser.parse("search Google for xplosole.com"))
    }

    @Test
    fun localCorrectionIsCapturedForConfirmation() {
        assertEquals(
            VoiceAction.LearnCorrection("Ally", "Ali"),
            OfflineCommandParser.parse("When I say Ally, I mean Ali")
        )
    }

    @Test
    fun localRelativeReminderUsesTheRequestedInterval() {
        val now = 1_000_000L
        assertEquals(
            VoiceAction.Remind("Call the office", now + 600_000L),
            OfflineCommandParser.parse("remind me to call the office in 10 minutes", now)
        )
    }
}

