package org.schabi.newpipe.enhancements.refreshqueue

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.enhancements.refreshcooldown.Res
import org.w3c.dom.Element

/**
 * AC-13, AC-6, AC-7, AC-8, AC-11 (plan section 8): the feature's values file, read as XML.
 * "All new texts are translatable; English is delivered."
 *
 * Not shown here: the texts on a screen and the fallback in another language (device steps).
 */
class RefreshQueueResourcesTest {
    private val file = "values/enhancements_refresh_queue.xml"
    private fun root(): Element = Res.document("AC-13", file).documentElement
    private fun string(name: String): Element =
        Res.elements(root(), "string").singleOrNull { it.getAttribute("name") == name }
            ?: throw AssertionError("AC-13: app/src/main/res/$file must have one <string name=\"$name\">")
    private fun plural(name: String, quantity: String): String {
        val plural = Res.elements(root(), "plurals").singleOrNull { it.getAttribute("name") == name }
            ?: throw AssertionError("AC-13: app/src/main/res/$file must have one <plurals name=\"$name\">")
        return Res.elements(plural, "item").single { it.getAttribute("quantity") == quantity }.textContent
    }

    /** Plan section 8: six strings and two plurals, and nothing else. */
    @Test
    fun ac13_theFileHasThePlansNames_andNoOther() {
        assertEquals(
            listOf(
                "enh_refresh_queue_all_waiting", "enh_refresh_queue_already_running", "enh_refresh_queue_already_waiting",
                "enh_refresh_queue_line_waiting", "enh_refresh_queue_waits", "enh_refresh_queue_waits_behind"
            ),
            Res.elements(root(), "string").map { it.getAttribute("name") }.sorted()
        )
        assertEquals(
            listOf("enh_refresh_queue_nothing_refreshed", "enh_refresh_queue_notification_waiting"),
            Res.elements(root(), "plurals").map { it.getAttribute("name") }.sorted()
        )
    }

    /** AC-6, AC-7: the English texts. */
    @Test
    fun ac6_theEnglishTexts() {
        assertEquals("Refreshing %1\$s first. This feed is refreshed after it.", string("enh_refresh_queue_waits_behind").textContent)
        assertEquals("Another refresh is running. This feed is refreshed after it.", string("enh_refresh_queue_waits").textContent)
        assertEquals("This feed is already being refreshed.", string("enh_refresh_queue_already_running").textContent)
        assertEquals("This feed is already waiting to be refreshed.", string("enh_refresh_queue_already_waiting").textContent)
        assertEquals("A refresh of all channels is already waiting. It includes this feed.", string("enh_refresh_queue_all_waiting").textContent)
        assertEquals("Waiting for another refresh to finish", string("enh_refresh_queue_line_waiting").textContent)
    }

    /** AC-8, AC-11: the plurals, with `one` and `other`, and one number each. */
    @Test
    fun ac8_ac11_thePlurals() {
        assertEquals("%d more waiting", plural("enh_refresh_queue_notification_waiting", "one"))
        assertEquals("%d more waiting", plural("enh_refresh_queue_notification_waiting", "other"))
        assertEquals("Nothing refreshed: %d channel was refreshed recently", plural("enh_refresh_queue_nothing_refreshed", "one"))
        assertEquals("Nothing refreshed: all %d channels were refreshed recently", plural("enh_refresh_queue_nothing_refreshed", "other"))
        assertEquals("Nothing refreshed: all 212 channels were refreshed recently", String.format(plural("enh_refresh_queue_nothing_refreshed", "other"), 212))
    }

    /** AC-13: every text is translatable (no `translatable="false"`), and none is in upstream's files. */
    @Test
    fun ac13_everyTextIsTranslatable() {
        val all = Res.elements(root(), "string") + Res.elements(root(), "plurals")
        assertEquals(emptyList<String>(), all.filter { it.getAttribute("translatable") == "false" }.map { it.getAttribute("name") })
        val upstream = Res.document("AC-13", "values/strings.xml").documentElement
        assertEquals(
            "PROCESS.md: new strings never go into upstream's strings.xml",
            emptyList<String>(),
            Res.elements(upstream, "string").map { it.getAttribute("name") }.filter { it.startsWith("enh_refresh_queue") }
        )
    }
}
