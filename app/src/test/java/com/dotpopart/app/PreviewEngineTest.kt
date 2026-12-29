package com.dotpopart.app

import androidx.compose.runtime.snapshots.Snapshot
import com.dotpopart.app.ui.PreviewEngine
import com.dotpopart.engine.AppCueAnims
import com.dotpopart.engine.Geo
import com.dotpopart.engine.Inputs
import com.dotpopart.engine.ToyCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 画面のプレビュー。 */
class PreviewEngineTest {
    private val engine = PreviewEngine(Inputs())
    private val geo = Geo.PHONE_4A_PRO

    private fun toy(key: String = "L:pong") = engine.frame(key, ToyCatalog["pong"]!!, emptyMap(), geo)
    private fun cue(key: String = "C:lens") = engine.cueFrame(key, geo, live = true) { AppCueAnims.create("scan_d", it) }

    private fun tick() {
        engine.step(0.1)
        engine.publish()
    }

    /** [block] の中で読んだ Compose の State の数。組み立ての中で読むと、変わるたびに組み立て直される。 */
    private fun stateReads(block: () -> Unit): Int {
        val seen = HashSet<Any>()
        Snapshot.observe(readObserver = { seen.add(it) }) { block() }
        return seen.size
    }

    /** コマを受け取るだけなら State を読まない（読むと、カードが1秒に10回組み立て直される。docs/review.md の R3-1）。 */
    @Test
    fun gettingAFrameDoesNotSubscribe() {
        assertEquals(1, stateReads { engine.version }) // 数え方が合っていること
        assertEquals(0, stateReads { toy(); cue() })
        tick()
        assertEquals(0, stateReads { toy(); cue() })
    }

    /** 画面に出ている（描く段階で touch している）プレビューは残って動き続け、出ていないものは約3秒で捨てる。 */
    @Test
    fun onlyDrawnPreviewsAreKept() {
        val drawn = toy("L:pong")
        val drawnCue = cue("C:lens")
        val hidden = toy("L:hidden")
        val hiddenCue = cue("C:hidden")
        val before = drawn.toList()
        repeat(40) {
            tick()
            engine.touch(drawn)
            engine.touch(drawnCue)
        }
        assertTrue(drawn.toList() != before)
        assertSame(drawn, toy("L:pong"))
        assertSame(drawnCue, cue("C:lens"))
        assertNotSame(hidden, toy("L:hidden"))
        assertNotSame(hiddenCue, cue("C:hidden"))
    }

    /** 「アニメーションを削除」のとき、一覧などのプレビューは1コマで止まり、設定シートだけ動く。CLOCK は分が変わったら直す。 */
    @Test
    fun stillShowsOneFrameExceptTheSheet() {
        val inputs = Inputs().apply { epochMillis = 0L }
        val e = PreviewEngine(inputs).apply { still = true }
        fun f(key: String, id: String) = e.frame(key, ToyCatalog[id]!!, emptyMap(), geo)
        val list = f("L:pong", "pong")
        val clock = f("L:clock", "clock")
        val sheet = f(PreviewEngine.SHEET, "pong")
        val movie = e.cueFrame("C:netflix", geo, live = true) { AppCueAnims.create("curtain_m", it) }
        val start = list.toList()
        fun run() = repeat(20) {
            inputs.epochMillis += 100
            e.step(0.1)
            e.publish()
            for (x in listOf(list, clock, sheet, movie)) e.touch(x)
        }
        run()
        val shown = listOf(list.toList(), clock.toList(), movie.toList())
        val sheetShown = sheet.toList()
        assertTrue(shown[0] != start) // 始まりのコマではなく、少し進めたコマで止まる
        assertTrue(movie.any { it > 0f }) // 使っている間は消灯のアプリも、何か見える
        run()
        assertEquals(shown, listOf(list.toList(), clock.toList(), movie.toList()))
        assertTrue(sheet.toList() != sheetShown)
        inputs.epochMillis += 60_000
        run()
        assertTrue(clock.toList() != shown[1])
        assertEquals(shown[0], list.toList())
        e.still = false
        run()
        assertTrue(list.toList() != shown[0])
    }

    /** スクロール中とシート・メニューを動かしている間は描き直しを止め、両方が終わったら動き出す。 */
    @Test
    fun redrawPausesWhileMoving() {
        val f = toy()
        tick()
        val version = engine.version
        val held = f.toList()
        fun checkHeld() {
            repeat(10) { tick() }
            assertEquals(version, engine.version)
            assertEquals(held, f.toList())
        }
        engine.scrolling = true
        checkHeld()
        engine.overlayMoving = true
        checkHeld()
        engine.scrolling = false
        checkHeld()
        engine.overlayMoving = false
        tick()
        assertEquals(version + 1, engine.version)
        assertTrue(f.toList() != held)
    }
}
