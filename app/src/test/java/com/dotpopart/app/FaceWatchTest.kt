package com.dotpopart.app

import com.dotpopart.app.data.AppSettings
import com.dotpopart.app.data.Rotation
import com.dotpopart.app.data.RotationInterval
import com.dotpopart.app.glyph.FaceWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 向きの判定。システムのセンサーの値は 0：手に持っている、1：画面が上、2：伏せている（docs/spec.md の 2.1）。 */
class FaceWatchTest {
    private val face = FaceWatch()

    /** [from] から [until] の手前まで 0.1 秒ごとに見て、「伏せた瞬間」になった時刻を返す。 */
    private fun flips(from: Long, until: Long, sys: Int, az: Float) =
        (from until until step 100).filter { face.update(it, sys, az) }

    @Test
    fun systemSensorDecidesAtOnce() {
        assertTrue(face.update(10_000, 2, 9.8f)) // センサーがあれば、加速度は見ない
        assertTrue(face.faceDown)
        assertFalse(face.update(10_100, 2, 9.8f)) // 伏せた瞬間だけ
        assertFalse(face.update(20_000, 1, -9.8f))
        assertFalse(face.faceDown)
        assertTrue(face.flatUp)
        assertFalse(face.update(21_000, 0, 9.8f))
        assertFalse(face.flatUp)
    }

    /** 表に返してすぐ（3秒未満）伏せ直したときは、伏せたと数えない。 */
    @Test
    fun quickReturnIsNotAFlip() {
        for (sys in listOf(true, false)) {
            val f = FaceWatch()
            fun step(from: Long, until: Long, down: Boolean) = (from until until step 100).count {
                f.update(it, if (!sys) -1 else if (down) 2 else 0, if (down) -9.8f else 0f)
            }
            assertEquals("sys=$sys", 1, step(10_000, 20_000, down = true))
            step(20_000, 22_000, down = false)
            assertEquals("sys=$sys", 0, step(22_000, 30_000, down = true))
            step(30_000, 34_000, down = false)
            assertEquals("sys=$sys", 1, step(34_000, 40_000, down = true))
        }
    }

    /** センサーがない端末では加速度で決める。0.6 秒続いてから伏せたとみなし、斜めの間（−7〜−4）は変えない。 */
    @Test
    fun accelerometerFallbackSettles() {
        assertEquals(listOf(10_600L), flips(10_000, 12_000, -1, -9.8f))
        assertTrue(face.faceDown)
        flips(12_000, 20_000, -1, -5f)
        assertTrue(face.faceDown)
        flips(20_000, 20_600, -1, 0f)
        assertTrue(face.faceDown)
        flips(20_600, 20_700, -1, 0f)
        assertFalse(face.faceDown)
        flips(21_000, 30_000, -1, -5f)
        assertFalse(face.faceDown)
        // 続いていなければ数え直す
        flips(30_000, 30_500, -1, -9.8f)
        flips(30_500, 30_600, -1, 0f)
        assertEquals(listOf(31_200L), flips(30_600, 32_000, -1, -9.8f))
    }

    /** 画面を上にして置いたのは 1 秒続いてから。少し揺れても（7 より上）置いたままとみなす。 */
    @Test
    fun accelerometerFallbackFlatUp() {
        flips(10_000, 11_000, -1, 9.8f)
        assertFalse(face.flatUp)
        flips(11_000, 11_100, -1, 9.8f)
        assertTrue(face.flatUp)
        flips(11_100, 12_000, -1, 7.5f)
        assertTrue(face.flatUp)
        flips(12_000, 12_100, -1, 6.5f)
        assertFalse(face.flatUp)
        flips(12_100, 20_000, -1, 7.5f)
        assertFalse(face.flatUp)
    }

    /**
     * 「伏せるたび」のローテーションが、伏せたときに切り替わる（docs/review.md の 5）。
     * 以前は、向きの判定が端末の種類を見て、Phone (3) では一度も伏せたことにならなかった。
     */
    @Test
    fun flipDrivesRotation() {
        val s = AppSettings(rotationEnabled = true, rotationToys = setOf("pong", "life"), rotationInterval = RotationInterval.FLIP)
        val switches = (0 until 600).count { k ->
            val now = 10_000L + k * 100
            Rotation.due(s, now, face.update(now, if (k / 100 % 2 == 1) 2 else 0, 0f)) // 10 秒ごとに伏せる・返す
        }
        assertEquals(3, switches)
    }
}
