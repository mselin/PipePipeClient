package org.schabi.newpipe.enhancements.refreshqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.schabi.newpipe.enhancements.refreshcooldown.Sources

/**
 * Plan section 8: the six lines this feature adds to two upstream files, read as text. The
 * glue they call needs a running service and a fragment, so on the JVM this scan is the
 * contract: each line whole, between the neighbours the plan names, and nothing else marked.
 *
 * Until the Code layer adds the lines, every test that looks for one fails with "must have
 * exactly one line".
 */
class RefreshQueueWiringTest {
    private companion object {
        const val MARKER = "ENH:refresh-queue"
        const val G = "org.schabi.newpipe.enhancements.refreshqueue"
        const val SERVICE = "java/org/schabi/newpipe/local/feed/service/FeedLoadService.kt"
        const val FRAGMENT = "java/org/schabi/newpipe/local/feed/FeedFragment.kt"
        const val COOLDOWN = "java/org/schabi/newpipe/enhancements/refreshcooldown"

        const val ARRIVED = "if (intent != null) $G.QueueService.arrived(intent, loadingDisposable != null) // $MARKER"
        const val CONTINUE = "if ($G.QueueService.continueWith(this) { loadingDisposable = null; feedLoadManager = FeedLoadManager(this); " +
            "onStartCommand(it, 0, 0) }) return // $MARKER"
        const val SUB_TEXT = "notificationBuilder.setSubText($G.QueueService.waitingText(this)) // $MARKER"
        const val CANCELLED = "$G.QueueService.cancelled() // $MARKER"
        const val BIND = "$G.QueuePage.bind(this, groupId, groupName) { updateRefreshViewState() } // $MARKER"
        const val LINE = "$G.QueuePage.waitingLine(requireContext(), groupId)?.let { feedBinding.refreshText.text = it } // $MARKER"
    }

    private class Text(val ac: String, val path: String) {
        val lines: List<String> = Sources.lines(ac, path).map { it.trim() }

        /** The index of the one line that is exactly [line]. */
        fun one(line: String): Int {
            val found = lines.indices.filter { lines[it] == line }
            if (found.size != 1) fail("$ac: app/src/main/$path must have exactly one line `$line`, found ${found.size}")
            return found[0]
        }

        /** The first index at or after [from] whose line is not blank. */
        fun nextCode(from: Int): String = lines.drop(from).first { it.isNotEmpty() }

        fun marked(): List<String> = lines.filter { Sources.carries(it, MARKER) }

        /** The name of the function whose body holds line [index]: the nearest `fun` above it. */
        fun functionAround(index: Int): String {
            for (i in index downTo 0) {
                Regex("""\bfun (\w+)\(""").find(lines[i])?.let { return it.groupValues[1] }
            }
            return ""
        }
    }

    // ---- FeedLoadService.kt: 4 added ----

    /** AC-1: a start is handed to the queue before upstream's test that drops it. */
    @Test
    fun ac1_wiring_service_aStartIsHandedToTheQueueBeforeUpstreamDropsIt() {
        val file = Text("AC-1", SERVICE)
        val hook = file.one(ARRIVED)

        assertEquals("onStartCommand", file.functionAround(hook))
        assertEquals("the line is directly before upstream's test", "if (intent == null || loadingDisposable != null) {", file.lines[hook + 1])
        assertEquals("upstream still returns without starting", "return START_NOT_STICKY", file.lines[hook + 2])
    }

    /** AC-1, AC-2: every end goes through stopService(); with requests waiting the service does not stop. */
    @Test
    fun ac2_wiring_service_theEndOfARefreshContinuesWithTheQueue() {
        val file = Text("AC-2", SERVICE)
        val hook = file.one(CONTINUE)

        assertEquals("stopService", file.functionAround(hook))
        assertEquals("upstream disposes first", "disposeAll()", file.lines[hook - 1])
        assertEquals("private fun stopService() {", file.lines[hook - 2])
        assertEquals("ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)", file.lines[hook + 1])
        assertEquals("stopSelf()", file.lines[hook + 2])
        // success and failure both end in stopService()
        val calls = file.lines.indices.filter { file.lines[it] == "stopService()" }.map { file.functionAround(it) }
        assertEquals("AC-2: the success callback and handleError call stopService()", listOf("onStartCommand", "handleError"), calls)
    }

    /** AC-8: the notification says how many requests wait, each time upstream updates it. */
    @Test
    fun ac8_wiring_service_theNotificationCountsTheWaitingRequests() {
        val file = Text("AC-8", SERVICE)
        val hook = file.one(SUB_TEXT)

        assertEquals("updateNotificationProgress", file.functionAround(hook))
        assertEquals("notificationManager.notify(NOTIFICATION_ID, notificationBuilder.build())", file.nextCode(hook + 1))
    }

    /** AC-9: Cancel empties the queue before upstream ends the running refresh. */
    @Test
    fun ac9_wiring_service_cancelEmptiesTheQueueFirst() {
        val file = Text("AC-9", SERVICE)
        val hook = file.one(CANCELLED)

        assertEquals("if (intent?.action == ACTION_CANCEL) {", file.lines[hook - 1])
        assertEquals("feedLoadManager.cancel()", file.lines[hook + 1])
    }

    /** Plan section 8: four lines in the service, in this order, and `refresh-cooldown`'s start line untouched. */
    @Test
    fun wiring_service_fourLines_andTheParentsLineIsWhole() {
        val file = Text("plan section 8", SERVICE)

        assertEquals(listOf(ARRIVED, CONTINUE, SUB_TEXT, CANCELLED), file.marked())
        file.one(
            "loadingDisposable = feedLoadManager.startLoading(groupId, cooldownForced = intent.getLongArrayExtra(" +
                "org.schabi.newpipe.enhancements.refreshcooldown.SkipReports.EXTRA_FORCED)) // ENH:refresh-cooldown"
        )
        assertEquals("the service still makes its first loader in onCreate", "onCreate", file.functionAround(file.one("feedLoadManager = FeedLoadManager(this)")))
    }

    // ---- FeedFragment.kt: 2 added ----

    /** AC-6, AC-7: the page is bound to the queue next to its own state observer. */
    @Test
    fun ac6_wiring_page_isBoundNextToItsStateObserver() {
        val file = Text("AC-6", FRAGMENT)
        val hook = file.one(BIND)

        assertTrue("the line is in onViewCreated", hook > file.one("override fun onViewCreated(rootView: View, savedInstanceState: Bundle?) {"))
        assertEquals("viewModel.stateLiveData.observe(viewLifecycleOwner) { it?.let(::handleResult) }", file.lines[hook - 1])
    }

    /** AC-7: the waiting line is written last in updateRefreshViewState(), after `feed-live-update`'s counts. */
    @Test
    fun ac7_wiring_page_theWaitingLineIsWrittenLast() {
        val file = Text("AC-7", FRAGMENT)
        val hook = file.one(LINE)

        assertEquals("updateRefreshViewState", file.functionAround(hook))
        assertTrue(
            "the line above is feed-live-update's progress line",
            file.lines[hook - 1].startsWith("(viewModel.stateLiveData.value as? FeedState.ProgressState)?.takeIf { it.items != null }?.let { feedBinding.refreshText.text = ") &&
                file.lines[hook - 1].endsWith("// ENH:feed-live-update")
        )
        assertEquals("it is the function's last line", "}", file.lines[hook + 1])
    }

    /** Plan section 8: two lines in the page; the earlier features' lines that this one stands next to are whole. */
    @Test
    fun wiring_page_twoLines_andTheNeighboursAreWhole() {
        val file = Text("plan section 8", FRAGMENT)

        assertEquals(listOf(BIND, LINE), file.marked())
        // AC-6: the pull indicator of a page that is not concerned is still taken back by feed-live-update's line
        file.one("if (org.schabi.newpipe.enhancements.feedliveupdate.FeedRefreshLog.app.runningElsewhere(groupId)) feedBinding.swipeRefreshLayout.isRefreshing = false // ENH:feed-live-update")
        // AC-10: refresh-cooldown's report line is still the last line of handleResult
        val report = file.one("if (result is FeedState.LoadedState) org.schabi.newpipe.enhancements.refreshcooldown.SkippedMessageUi.offer(this, groupId, result.itemsErrors.isNotEmpty()) // ENH:refresh-cooldown")
        assertEquals("handleResult", file.functionAround(report))
        // AC-12: upstream's own start of a refresh is not edited
        assertEquals("reloadContent", file.functionAround(file.one("putExtra(FeedLoadService.EXTRA_GROUP_ID, groupId)")))
    }

    // ---- nothing else ----

    /** AC-12, plan section 8: the marker is in these two upstream files and nowhere else under `app/src/main`. */
    @Test
    fun ac12_wiring_onlyTheTwoFilesAreMarked() {
        val main = Sources.main("")
        val found = main.walkTopDown().filter { it.isFile && (it.extension in setOf("kt", "java", "xml")) }
            .filter { file -> file.readLines().any { Sources.carries(it, MARKER) } }
            .map { it.relativeTo(main).path.replace('\\', '/') }.sorted().toList()

        assertEquals(listOf(FRAGMENT, SERVICE).sorted(), found)
    }

    // ---- the three files of refresh-cooldown (plan section 7) ----

    private fun code(name: String): String =
        Sources.lines("AC-10", "$COOLDOWN/$name").filterNot { it.trim().startsWith("*") || it.trim().startsWith("/") }.joinToString("\n")

    /** AC-10: a new refresh clears its own feed's report only, and the end publishes per feed with the number loaded. */
    @Test
    fun ac10_wiring_cooldownRefresh_usesTheReportsPerFeed() {
        val text = code("CooldownRefresh.kt")

        assertEquals(1, Sources.count(text, "EndReports.app.clear(groupId)"))
        assertEquals(1, Sources.count(text, "EndReports.app.publish(groupId, skipped, loaded, SystemClock.elapsedRealtime())"))
        assertEquals("the single slot is no longer written", 0, Sources.count(text, "SkipReports.app"))
        assertTrue("the notification check still touches no report", Sources.count(text, "if (!ignore) ") >= 2)
    }

    /** AC-10, AC-11: the message takes the feed's own report and picks its text by "nothing loaded". */
    @Test
    fun ac11_wiring_skippedMessage_takesTheFeedsReport_andPicksTheText() {
        val text = code("SkippedMessageUi.kt")

        assertEquals(1, Sources.count(text, "EndReports.app.take(groupId, SystemClock.elapsedRealtime())"))
        assertEquals(0, Sources.count(text, "SkipReports.app"))
        assertEquals(1, Sources.count(text, "QueueTexts.nothingRefreshed(report)"))
        assertEquals(1, Sources.count(text, "R.plurals.enh_refresh_queue_nothing_refreshed"))
        assertEquals("today's text stays for a refresh that skipped only some", 1, Sources.count(text, "R.plurals.enh_refresh_cooldown_skipped"))
        assertEquals("Refresh anyway still starts the service with the ids", 1, Sources.count(text, ".putExtra(SkipReports.EXTRA_FORCED, report.skipped.toLongArray())"))
    }

    /** Plan section 7: `SkipReports` keeps its constants, which the service's marked line and this feature use. */
    @Test
    fun ac10_wiring_skipReportsKeepsItsConstants() {
        val text = code("SkipReports.kt")

        for (constant in listOf("const val OFFER_MILLIS = 60_000L", "const val MESSAGE_MILLIS = 8_000", "const val ERROR_MESSAGE_WAIT_MILLIS = 3_500L", "const val EXTRA_FORCED")) {
            assertEquals("SkipReports.kt keeps `$constant`", 1, Sources.count(text, constant))
        }
    }

    // ---- the new files (plan section 2) ----

    /** Plan section 2: the package holds the six files, and the four plain ones import nothing of Android. */
    @Test
    fun thePackageHasThePlansFiles_andThePlainOnesAreplain() {
        val dir = Sources.main("java/org/schabi/newpipe/enhancements/refreshqueue")
        val plain = listOf("EndReports.kt", "EndWait.kt", "QueueTexts.kt", "RefreshQueue.kt")
        val glue = listOf("QueuePage.kt", "QueueService.kt")

        assertEquals((plain + glue).sorted(), (dir.listFiles() ?: emptyArray()).filter { it.isFile }.map { it.name }.sorted())
        for (name in plain) {
            val imports = dir.resolve(name).readLines().filter { it.trim().startsWith("import ") }
            assertEquals(
                "$name must not import Android classes or the app's resources",
                emptyList<String>(),
                imports.filter { it.contains("import android.") || it.contains("import androidx.") || it.contains(".rxjava3.android.") || it.endsWith("newpipe.R") }
            )
        }
        assertFalse("the queue is used on the main thread only and says so", !dir.resolve("RefreshQueue.kt").readText().contains("main thread"))
    }
}
