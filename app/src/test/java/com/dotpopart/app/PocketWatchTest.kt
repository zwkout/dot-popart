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
    fun settlesAfterThreeSecondsAndLeavesAtOnce() {
        assertFalse(at(10_000))
        assertFalse(at(12_900))
        assertTrue(at(13_000))
        assertFalse(at(13_100, near = false))
        // 出し入れしたら数え直す
        assertFalse(at(13_200))
        assertFalse(at(16_100))
        assertTrue(at(16_200))
    }

    /** 画面がついている・伏せている・通話中は、ふさがっていてもポケットとみなさない。 */
    @Test
    fun coveredButVisibleIsNotAPocket() {
        at(10_000)
        assertTrue(at(13_000))
        assertFalse(at(13_100, screenOn = true))
        at(20_000)
        assertTrue(at(23_000))
        assertFalse(at(23_100, faceDown = true))
        at(30_000)
        assertTrue(at(33_000))
        assertFalse(at(33_100, inCall = true))
        assertFalse(at(40_000, inCall = true))
    }
}
