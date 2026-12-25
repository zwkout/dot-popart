package com.dotpopart.app

import com.dotpopart.app.data.AppSettings
import com.dotpopart.app.data.ButtonAction
import com.dotpopart.app.data.RotationInterval
import com.dotpopart.app.glyph.ToyPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 今出すおもちゃの決め方（ローテーション・Glyph ボタン・書き込みが反映されるまでの間）。 */
class ToyPickerTest {
    private val hour = 60 * 60_000L
    private val t0 = 1_800_000_000_000L
    private val saved = ArrayList<String>()
    private val picker = ToyPicker(object : ToyPicker.Actions {
        override fun markRotationStart(wall: Long) { saved.add("mark ${wall - t0}") }
        override fun saveSwitch(id: String, wall: Long, rotation: Boolean) { saved.add("$id ${wall - t0} $rotation") }
        override fun act() { saved.add("act") }
    })
    private val rotating = AppSettings(
        activeToy = "pong",
        rotationEnabled = true,
        rotationToys = setOf("pong", "life", "globe"),
        rotationCursor = "pong",
        rotationLastSwitch = t0,
    )

    private fun decide(s: AppSettings, ms: Long, press: Boolean = false, flipped: Boolean = false, shown: String? = s.activeToy) =
        picker.decide(s, flipped, press, shown, t0 + ms)

    @Test
    fun showsTheActiveToy() {
        assertEquals("maze", decide(AppSettings(activeToy = "maze"), 0))
        assertEquals("pong", decide(rotating, hour - 1))
        assertEquals(emptyList<String>(), saved)
    }

    /** 切り替えたら、設定に反映されるまでの間も新しいおもちゃを出し、二重に切り替えない。 */
    @Test
    fun rotationSwitchesOnceWhileSaving() {
        assertEquals("life", decide(rotating, hour))
        for (ms in 100L..2_900L step 100) assertEquals("life", decide(rotating, hour + ms))
        assertEquals(listOf("life $hour true"), saved)
        val stored = rotating.copy(activeToy = "life", rotationCursor = "life", rotationLastSwitch = t0 + hour)
        assertEquals("life", decide(stored, hour + 3_000))
        assertNull(picker.pending)
        assertEquals("life", decide(stored, 2 * hour - 1))
        assertEquals("globe", decide(stored, 2 * hour))
    }

    /** 反映されたあとは、アプリで選んだおもちゃをすぐに出す。 */
    @Test
    fun choiceAfterSavingWinsAtOnce() {
        decide(rotating, hour)
        val stored = rotating.copy(activeToy = "life", rotationCursor = "life", rotationLastSwitch = t0 + hour)
        decide(stored, hour + 200)
        assertEquals("maze", decide(stored.copy(activeToy = "maze"), hour + 300))
    }

    /** 反映されたところを見逃しても、3秒たてばアプリで選んだおもちゃに従う（docs/review.md の 9）。 */
    @Test
    fun pendingExpiresWhenNeverReflected() {
        decide(rotating, hour)
        val chosen = rotating.copy(activeToy = "maze", rotationCursor = "life", rotationLastSwitch = t0 + hour)
        assertEquals("life", decide(chosen, hour + 2_900))
        assertEquals("maze", decide(chosen, hour + 3_000))
        assertEquals("maze", decide(chosen, hour + 10_000))
    }

    /** 初めて動いたときと、時計が戻ったときは、起点だけを1回保存する（docs/review.md の R2-5）。 */
    @Test
    fun rotationStartIsMarkedOnce() {
        val fresh = rotating.copy(rotationLastSwitch = 0L)
        for (ms in 0L..2_900L step 100) assertEquals("pong", decide(fresh, ms))
        assertEquals(listOf("mark 0"), saved)
    }

    /**
     * ローテーションで切り替えたあとに時計を戻しても、すぐに起点を取り直す。以前は、手元に覚えた書き込みの時刻が
     * 未来になり、戻した幅のぶんだけ「書き込み中」とみなして止まっていた。
     */
    @Test
    fun clockGoingBackDoesNotStallRotation() {
        decide(rotating, hour)
        saved.clear()
        val stored = rotating.copy(activeToy = "life", rotationCursor = "life", rotationLastSwitch = t0 + hour)
        assertEquals("life", decide(stored, -10 * hour))
        assertEquals(listOf("mark ${-10 * hour}"), saved)
        val marked = stored.copy(rotationLastSwitch = t0 - 10 * hour)
        assertEquals("globe", decide(marked, -9 * hour))
    }

    /** 反映を見逃したまま時計が戻っても、アプリで選んだおもちゃに従う。 */
    @Test
    fun clockGoingBackDropsPending() {
        decide(rotating, hour)
        assertEquals("maze", decide(rotating.copy(activeToy = "maze"), -10 * hour))
    }

    @Test
    fun flipSwitchesWhenAsked() {
        val flip = rotating.copy(rotationInterval = RotationInterval.FLIP)
        assertEquals("pong", decide(flip, 5 * hour))
        assertEquals("life", decide(flip, 5 * hour + 100, flipped = true))
    }

    /** 長押しが「次へ」のとき。ローテーション中は順番を進め、そうでなければ一覧の次を選んだことにする。 */
    @Test
    fun longPressGoesNext() {
        assertEquals("life", decide(rotating, 100, press = true))
        assertEquals("othello", decide(rotating.copy(rotationEnabled = false), 10_000, press = true))
        assertEquals(listOf("life 100 true", "othello 10000 false"), saved)
    }

    /** 長押しが「試し操作」のとき。効くおもちゃだけに行い、ないもの・実機で効かないもの（SPROUT）は「次へ」。 */
    @Test
    fun longPressActsOnlyWhereItWorks() {
        val act = AppSettings(buttonAction = ButtonAction.ACT)
        for (id in listOf("meteor", "marble", "aquarium")) assertEquals(id, decide(act.copy(activeToy = id), 0, press = true))
        assertEquals(listOf("act", "act", "act"), saved)
        saved.clear()
        assertEquals("aquarium", decide(act.copy(activeToy = "sprout"), 0, press = true))
        assertEquals("battery", decide(act.copy(activeToy = "clock"), 10_000, press = true))
        assertEquals(listOf("aquarium 0 false", "battery 10000 false"), saved)
    }

    /** 切り替えのフェードアウト中は、消えかけの前のおもちゃに試し操作をしない（docs/review.md の 8）。 */
    @Test
    fun longPressDoesNotReachTheFadingToy() {
        val s = AppSettings(activeToy = "marble", buttonAction = ButtonAction.ACT)
        assertEquals("marble", decide(s, 0, press = true, shown = "meteor"))
        assertEquals("marble", decide(s, 0, press = true, shown = null))
        assertEquals(emptyList<String>(), saved)
    }
}
