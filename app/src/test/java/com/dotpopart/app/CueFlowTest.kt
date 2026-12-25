package com.dotpopart.app

import com.dotpopart.app.data.AppCueTarget
import com.dotpopart.app.data.AppCueTargets
import com.dotpopart.app.glyph.CueFlow
import com.dotpopart.app.glyph.CueFlow.Phase
import com.dotpopart.engine.Geo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** アプリ連動の状態の移り変わり（docs/spec.md の 3.7）。START は 1.2 秒、END は 0.7 秒。 */
class CueFlowTest {
    private val a = AppCueTargets.byId("lens")!!
    private val b = AppCueTargets.byId("github")!!
    private var begins = 0
    private val flow = CueFlow { begins++ }

    /** サービスの刻み（0.1秒）で [ticks] 回進める。[blip] は、最初の刻みだけに渡す「開いてすぐ閉じたアプリ」。 */
    private fun run(want: AppCueTarget?, ticks: Int = 1, blip: AppCueTarget? = null) = repeat(ticks) { k ->
        flow.advance(want ?: blip.takeIf { k == 0 }, want, Geo.PHONE_4A_PRO, 0.1)
    }

    private fun check(phase: Phase, target: AppCueTarget) {
        assertEquals(phase, flow.phase)
        assertSame(target, flow.target)
    }

    @Test
    fun opensUsesAndCloses() {
        run(null, 5)
        assertEquals(Phase.IDLE, flow.phase)
        assertFalse(flow.visible)
        run(a)
        check(Phase.START, a)
        assertEquals(0.0, flow.elapsed, 0.0)
        run(a, 11)
        check(Phase.START, a)
        run(a, 2) // 1.2 秒を過ぎたら USE
        check(Phase.USE, a)
        run(a, 30)
        val used = flow.elapsed
        run(null)
        check(Phase.END, a)
        assertEquals(0.0, flow.elapsed, 0.0)
        assertEquals(used + 0.1, flow.u0, 1e-9) // END は USE の止まった位置から始める
        run(null, 6)
        check(Phase.END, a)
        run(null, 2) // 0.7 秒を過ぎたらおもちゃに戻る
        assertEquals(Phase.IDLE, flow.phase)
        assertEquals(1, begins)
    }

    /** START の途中で閉じたら、END を頭から（u0 = 0）。前に開いたときの u0 は残らない。 */
    @Test
    fun closingDuringStartEndsFromZero() {
        run(a, 40)
        run(null, 10)
        assertTrue(flow.u0 > 0)
        run(a, 5)
        check(Phase.START, a)
        run(null)
        check(Phase.END, a)
        assertEquals(0.0, flow.elapsed, 0.0)
        assertEquals(0.0, flow.u0, 0.0)
    }

    /** END の途中で同じアプリを開いたら、START を頭から。 */
    @Test
    fun reopeningDuringEndStartsOver() {
        run(a, 20)
        run(null, 4)
        check(Phase.END, a)
        run(a)
        check(Phase.START, a)
        assertEquals(0.0, flow.elapsed, 0.0)
        assertEquals(2, begins)
    }

    /** A から B へ直接切り替わったら、A の END を最後まで出してから B の START。 */
    @Test
    fun switchingAppsFinishesTheEndFirst() {
        run(a, 20)
        run(b)
        check(Phase.END, a)
        run(b, 6)
        check(Phase.END, a)
        run(b, 2)
        check(Phase.START, b)
        assertEquals(b.animId, "git_b")
        assertEquals(b.anim(Geo.PHONE_4A_PRO).javaClass, flow.anim!!.javaClass)
    }

    /** 開いてすぐ閉じたとき（2回の読み出しの間）も、START を出してから END に移る。 */
    @Test
    fun blipPlaysStartThenEnd() {
        run(null, 1, blip = a)
        check(Phase.START, a)
        run(null)
        check(Phase.END, a)
        run(null, 9)
        assertEquals(Phase.IDLE, flow.phase)
        assertEquals(1, begins)
    }

    /** A の END の途中で B を開いてすぐ閉じても、A の END のあとに B を出す。 */
    @Test
    fun blipDuringEndWaitsForTheEnd() {
        run(a, 20)
        run(null, 2)
        run(null, 1, blip = b)
        check(Phase.END, a)
        run(null, 4)
        check(Phase.END, a)
        while (flow.phase == Phase.END) run(null)
        check(Phase.START, b)
        run(null, 10)
        assertEquals(Phase.IDLE, flow.phase) // 覚えていた B は1回だけ
    }
}
