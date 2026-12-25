package com.dotpopart.app

import com.dotpopart.app.ui.components.SlideDrag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** シートとメニューを指で動かしたときの位置と、離したときの判定。 */
class SlideDragTest {
    private val drag = SlideDrag()

    /** 同じコマの中で続けて動かしても（progress がまだ古くても）、前の分を取りこぼさない（docs/review.md の R3-4）。 */
    @Test
    fun movesAddUpBeforeProgressCatchesUp() {
        assertEquals(0.9f, drag.move(100f, extent = 1000f, progress = 1f), 1e-6f)
        assertEquals(0.7f, drag.move(200f, extent = 1000f, progress = 1f), 1e-6f)
        assertEquals(0.8f, drag.move(-100f, extent = 1000f, progress = 1f), 1e-6f)
        assertEquals(1f, drag.move(-900f, extent = 1000f, progress = 1f), 0f)
        assertEquals(0f, drag.move(5000f, extent = 1000f, progress = 1f), 0f)
    }

    /** 引いて、開いた位置まで戻してから離しても、引いている状態を終える（docs/review.md の R3-2）。 */
    @Test
    fun releasingAtTheOpenPositionEndsTheDrag() {
        drag.move(50f, 1000f, 1f)
        drag.move(-50f, 1000f, 0.95f)
        assertTrue(drag.active)
        assertFalse(drag.takesFling(1f)) // 中身のスクロールに任せる
        assertFalse(drag.active)
    }

    /** 引いている途中で閉じたときも終える。次に引くときは、そのときの位置から始める。 */
    @Test
    fun cancelEndsTheDrag() {
        drag.move(400f, 1000f, 1f)
        drag.cancel()
        assertFalse(drag.active)
        assertEquals(0.9f, drag.move(100f, 1000f, 1f), 1e-6f)
    }

    /** 半分近く動かすか速く払えば閉じ、そうでなければ戻る。どちらでも、引いている状態は終わる。 */
    @Test
    fun releaseClosesOrReturns() {
        fun release(movedPx: Float, velocity: Float): Boolean {
            val d = SlideDrag()
            d.move(movedPx, 1000f, 1f)
            assertTrue(d.takesFling(1f - movedPx / 1000f))
            return d.release(velocity, 1f).also { assertFalse(d.active) }
        }
        assertFalse(release(300f, 0f))
        assertTrue(release(450f, 0f))
        assertTrue(release(50f, 2000f))
        assertFalse(release(800f, -2000f))
    }
}
