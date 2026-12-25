package com.dotpopart.app.glyph

import android.util.Log

/** 端末の向き（伏せている・画面を上にして置いている）を見張る（単体テストする）。 */
internal class FaceWatch {
    /** 伏せているか（背面の LED が上を向いている）。 */
    var faceDown = false
        private set

    /** 画面を上にして置いているか（システムが LED を消す）。 */
    var flatUp = false
        private set
    private var faceSince = 0L
    private var upSince = 0L
    private var flatSince = 0L

    /**
     * 伏せたかどうかを更新する。「伏せるたび」のために、伏せた瞬間なら true を返す。
     * Phone (3) でも「伏せるたび」に使うので、どの端末でも判定する（止めるのは (4a) Pro だけ。サービスの isPaused）。
     * [sys] はシステムの向きのセンサーの値（[InputHub.systemFace]）、[az] は画面に垂直な加速度（m/s²）。
     */
    fun update(now: Long, sys: Int, az: Float): Boolean {
        // システムの向きのセンサーがあれば、それに従う（LED の切り替えと完全にそろう）
        if (sys >= 0) {
            val down = sys == SYSTEM_FACE_DOWN
            flatUp = sys == SYSTEM_FLAT_UP
            if (down == faceDown) return false
            faceDown = down
            Log.i(TAG, if (down) "face down (system)" else "face up (system=$sys)")
            if (!down) {
                upSince = now
                return false
            }
            return now - upSince >= FLIP_MIN_UP_MS
        }
        // 画面を上にして置いたか（机の上など）
        if (!flatUp) {
            if (az > FLAT_UP_AZ) {
                if (flatSince == 0L) flatSince = now
                if (now - flatSince >= FLAT_SETTLE_MS) {
                    flatUp = true
                    flatSince = 0L
                    Log.i(TAG, "flat up")
                }
            } else {
                flatSince = 0L
            }
        } else if (az <= FLAT_UP_LOOSE_AZ) {
            flatUp = false
            Log.i(TAG, "picked up")
        }
        if (!faceDown) {
            if (az < FACE_DOWN_AZ) {
                if (faceSince == 0L) faceSince = now
                if (now - faceSince >= FACE_SETTLE_MS) {
                    faceDown = true
                    faceSince = 0L
                    Log.i(TAG, "face down")
                    return now - upSince >= FLIP_MIN_UP_MS
                }
            } else {
                faceSince = 0L
            }
        } else if (az > FACE_UP_AZ) {
            if (faceSince == 0L) faceSince = now
            if (now - faceSince >= FACE_SETTLE_MS) {
                faceDown = false
                faceSince = 0L
                upSince = now
                Log.i(TAG, "face up")
            }
        } else {
            faceSince = 0L
        }
        return false
    }

    companion object {
        private const val TAG = "DPA"

        /** システムの向きのセンサーの「伏せている」と「画面を上にして置いている」。 */
        const val SYSTEM_FACE_DOWN = 2
        private const val SYSTEM_FLAT_UP = 1

        /** 画面が下を向いた・上に戻ったとみなす加速度。 */
        private const val FACE_DOWN_AZ = -7f
        private const val FACE_UP_AZ = -4f

        /** 画面を上にして、ほぼ水平に置いたとみなす加速度と、そこから抜けたとみなす加速度（行ったり来たりしないよう、少し緩める）。 */
        private const val FLAT_UP_AZ = 8.5f
        private const val FLAT_UP_LOOSE_AZ = 7f
        private const val FACE_SETTLE_MS = 600L
        private const val FLAT_SETTLE_MS = 1000L
        private const val FLIP_MIN_UP_MS = 3000L
    }
}
