package org.schabi.newpipe.enhancements.refreshqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * AC-10, AC-11 (plan section 7): what each feed's last refresh skipped, one report per feed,
 * so that the start of the next refresh does not take away the message of the one before.
 */
class EndReportsTest {
    private val offer = 60_000L
    private fun reports() = EndReports(offerMillis = offer)

    /** AC-10: a report survives the start and the end of another feed's refresh. */
    @Test
    fun ac10_aReportSurvivesAnotherFeedsRefresh() {
        val reports = reports()
        reports.publish(1L, listOf(10L, 11L), loaded = 5, nowMillis = 1_000)

        reports.clear(2L)
        reports.publish(2L, listOf(20L), loaded = 0, nowMillis = 2_000)

        assertEquals(EndReport(1L, listOf(10L, 11L), nothingLoaded = false), reports.take(1L, 3_000))
        assertEquals(EndReport(2L, listOf(20L), nothingLoaded = true), reports.take(2L, 3_000))
    }

    /** A new refresh of the same feed clears what its last one skipped. */
    @Test
    fun ac10_aNewRefreshOfTheFeedClearsItsReport() {
        val reports = reports()
        reports.publish(1L, listOf(10L), loaded = 1, nowMillis = 1_000)

        reports.clear(1L)

        assertNull(reports.take(1L, 1_500))
    }

    /** `refresh-cooldown` AC-8: shown once, on the page of the feed that was refreshed. */
    @Test
    fun ac10_takenOnce_andOnlyByItsFeed() {
        val reports = reports()
        reports.publish(1L, listOf(10L), loaded = 1, nowMillis = 1_000)

        assertNull(reports.take(2L, 1_500))
        assertEquals(1, reports.take(1L, 1_500)!!.count)
        assertNull(reports.take(1L, 1_600))
    }

    /** `refresh-cooldown` AC-10: nothing skipped, no report; it also removes an older one of the feed. */
    @Test
    fun ac10_nothingSkipped_noReport() {
        val reports = reports()
        reports.publish(1L, listOf(10L), loaded = 1, nowMillis = 1_000)
        reports.publish(1L, emptyList(), loaded = 12, nowMillis = 2_000)

        assertNull(reports.take(1L, 2_500))
    }

    /** The offer ends after its time (a minute, as in `refresh-cooldown`), and the report is then gone. */
    @Test
    fun ac10_theOfferEndsAfterItsTime() {
        val reports = reports()
        reports.publish(1L, listOf(10L), loaded = 1, nowMillis = 1_000)
        assertEquals(1, reports.take(1L, 1_000 + offer)!!.count)

        reports.publish(1L, listOf(10L), loaded = 1, nowMillis = 1_000)
        assertNull(reports.take(1L, 1_001 + offer))
        assertNull("an expired report is not kept", reports.take(1L, 1_000))
    }

    /** AC-11: "nothing refreshed" is a refresh that loaded no channel and skipped at least one. */
    @Test
    fun ac11_nothingLoadedIsZeroLoadedChannels() {
        val reports = reports()
        reports.publish(1L, listOf(10L, 11L, 12L), loaded = 0, nowMillis = 0)
        reports.publish(2L, listOf(20L), loaded = 1, nowMillis = 0)

        assertEquals(true, reports.take(1L, 1)!!.nothingLoaded)
        assertEquals(false, reports.take(2L, 1)!!.nothingLoaded)
    }

    /** The list is copied: a later change of the loader's list does not change the report. */
    @Test
    fun ac10_theSkippedListIsCopied() {
        val reports = reports()
        val skipped = arrayListOf(10L, 11L)
        reports.publish(1L, skipped, loaded = 0, nowMillis = 0)
        skipped.clear()

        assertEquals(listOf(10L, 11L), reports.take(1L, 1)!!.skipped)
    }

    /** The default offer time is `refresh-cooldown`'s, and the app has one instance. */
    @Test
    fun theAppHasOneInstance() {
        assertEquals(60_000L, org.schabi.newpipe.enhancements.refreshcooldown.SkipReports.OFFER_MILLIS)
        assertEquals(true, EndReports.app === EndReports.app)
    }
}
