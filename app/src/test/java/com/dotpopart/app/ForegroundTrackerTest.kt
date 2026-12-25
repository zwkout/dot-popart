package com.dotpopart.app

import com.dotpopart.app.data.AppCueTargets
import com.dotpopart.app.glyph.ForegroundTracker
import com.dotpopart.app.glyph.ScreenEvent.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 前面のアプリの調べ方（docs/spec.md の 3.7）。 */
class ForegroundTrackerTest {
    private class E(val at: Long, val pkg: String, val cls: String, val kind: Kind, val readableAt: Long)

    private val shazam = AppCueTargets.byId("shazam")!!
    private val maps = AppCueTargets.byId("maps")!!
    private val home = "com.nothing.launcher"
    private val t0 = 1_000_000_000L
    private val log = ArrayList<E>()
    private val tracker = ForegroundTracker()

    /** [ms] は [t0] からの時刻。[late] だけ遅れて読めるようになる。 */
    private fun event(ms: Long, pkg: String, kind: Kind, cls: String = "Main", late: Long = 0) {
        log.add(E(t0 + ms, pkg, cls, kind, t0 + ms + late))
    }

    /** queryEvents と同じく、始まり以上・終わり未満のイベントを、時刻の順に渡す。 */
    private fun read(ms: Long) {
        val end = t0 + ms
        val begin = tracker.beginFor(end)
        val events = log.filter { it.at in begin until end && it.readableAt < end }.sortedBy { it.at }.iterator()
        tracker.read(end) { out ->
            if (!events.hasNext()) return@read false
            val e = events.next()
            out.packageName = e.pkg
            out.className = e.cls
            out.timeStamp = e.at
            out.kind = e.kind
            true
        }
    }

    private fun front(ms: Long) = tracker.packageAt(t0 + ms)

    @Test
    fun followsOpenAndClose() {
        event(0, home, Kind.RESUMED)
        read(100)
        assertEquals(home, front(100))
        event(1000, home, Kind.CLOSED)
        event(1010, shazam.packageName, Kind.RESUMED)
        read(1100)
        assertEquals(shazam.packageName, front(1100))
        assertEquals(shazam, tracker.takeOpened())
        assertNull(tracker.takeOpened())
        // 閉じたあと 0.7 秒は開いたままとみなす
        event(5000, shazam.packageName, Kind.CLOSED)
        read(5100)
        assertEquals(shazam.packageName, front(5100))
        assertEquals(shazam.packageName, front(5699))
        assertNull(front(5700))
    }

    /** ほかのアプリが前面に来たら、待たずに閉じたとみなす。 */
    @Test
    fun anotherAppClosesAtOnce() {
        event(0, shazam.packageName, Kind.RESUMED)
        event(500, shazam.packageName, Kind.CLOSED)
        event(510, home, Kind.RESUMED)
        read(600)
        assertEquals(home, front(600))
    }

    /** アプリの中で画面が移るとき、前の画面の STOPPED が次の画面の RESUMED のあとに届いても、開いたまま。 */
    @Test
    fun movingBetweenScreensKeepsTheAppOpen() {
        event(0, shazam.packageName, Kind.RESUMED, cls = "Splash")
        event(400, shazam.packageName, Kind.CLOSED, cls = "Splash")
        read(500)
        assertEquals(shazam.packageName, front(500)) // PAUSED と次の RESUMED が別々の読み出しに分かれても
        event(600, shazam.packageName, Kind.RESUMED, cls = "Main")
        event(900, shazam.packageName, Kind.CLOSED, cls = "Splash")
        read(1000)
        read(5000)
        assertEquals(shazam.packageName, front(5000))
    }

    /** 遅れて読めるようになったイベントも取りこぼさない。読み直しても、開いたと数えるのは1回だけ。 */
    @Test
    fun lateEventsAreReadOnce() {
        event(0, home, Kind.RESUMED)
        read(100)
        event(1000, shazam.packageName, Kind.RESUMED, late = 1500)
        for (ms in 600L..2100L step 500) {
            read(ms)
            assertEquals(home, front(ms))
            assertNull(tracker.takeOpened())
        }
        read(2600)
        assertEquals(shazam.packageName, front(2600))
        assertEquals(shazam, tracker.takeOpened())
        for (ms in 3100L..9100L step 500) {
            read(ms)
            assertEquals(shazam.packageName, front(ms))
            assertNull("$ms", tracker.takeOpened())
        }
    }

    /** 2回の読み出しの間に開いて閉じたアプリも分かる。 */
    @Test
    fun blipBetweenReadsIsNoticed() {
        event(0, home, Kind.RESUMED)
        read(100)
        event(200, shazam.packageName, Kind.RESUMED)
        event(400, shazam.packageName, Kind.CLOSED)
        event(410, home, Kind.RESUMED)
        read(600)
        assertEquals(home, front(600))
        assertEquals(shazam, tracker.takeOpened())
    }

    /**
     * 画面を上にして置いている間に開いて閉じたアプリで、持ち上げた直後に空打ちしない（docs/review.md の 6）。
     * 開いたままのアプリは、すぐに読み直して分かる。
     */
    @Test
    fun restartForgetsWhatHappenedWhilePaused() {
        event(0, home, Kind.RESUMED)
        read(100)
        assertFalse(tracker.due(10)) // 前に読んでから（端末の起動から）0.5 秒たつまでは読まない
        assertTrue(tracker.due(50_000))
        assertFalse(tracker.due(50_499))
        tracker.restart()
        assertTrue(tracker.due(50_499)) // 再開したらすぐに読む
        event(10_000, shazam.packageName, Kind.RESUMED)
        event(12_000, shazam.packageName, Kind.CLOSED)
        event(12_010, maps.packageName, Kind.RESUMED)
        read(60_000)
        assertEquals(maps.packageName, front(60_000))
        assertNull(tracker.takeOpened())
        // 再開したあとに開いたアプリは、いつもどおり分かる
        event(61_000, shazam.packageName, Kind.RESUMED)
        read(61_100)
        assertEquals(shazam, tracker.takeOpened())
    }

    /** 止める前に開いていて、まだ渡していなかったアプリも、再開後には出さない。 */
    @Test
    fun restartDropsPendingOpen() {
        event(0, home, Kind.RESUMED)
        read(100)
        event(200, shazam.packageName, Kind.RESUMED)
        read(300)
        tracker.restart()
        assertNull(front(300))
        assertNull(tracker.takeOpened())
    }
}
