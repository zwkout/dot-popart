package com.dotpopart.app

import com.dotpopart.app.glyph.PocketWatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ポケットの中の判定。 */
class PocketWatchTest {
    private val pocket = PocketWatch()

    private fun at(now: Long, near: Boolean = true, screenOn: Boolean = false, faceDown: Boolean = false, inCall: Boolean = false): Boolean {
        pocket.update(now, near, screenOn, faceDown, inCall)
        return pocket.inPocket
    }

    @Test
    fun settlesAfterTenSecondsAndLeavesAtOnce() {
        assertFalse(at(10_000))
        assertFalse(at(14_600)) // 手に持って伏せるまでにふさがる長さ（実機で 4.6 秒）
        assertFalse(at(19_900))
        assertTrue(at(20_000))
        assertFalse(at(20_100, near = false))
        // 出し入れしたら数え直す
        assertFalse(at(20_200))
        assertFalse(at(30_100))
        assertTrue(at(30_200))
    }

    /** 画面がついている・伏せている・通話中は、ふさがっていてもポケットとみなさない。 */
    @Test
    fun coveredButVisibleIsNotAPocket() {
        at(10_000)
        assertTrue(at(20_000))
        assertFalse(at(20_100, screenOn = true))
        at(30_000)
        assertTrue(at(40_000))
        assertFalse(at(40_100, faceDown = true))
        at(50_000)
        assertTrue(at(60_000))
        assertFalse(at(60_100, inCall = true))
        assertFalse(at(80_000, inCall = true))
    }
}
