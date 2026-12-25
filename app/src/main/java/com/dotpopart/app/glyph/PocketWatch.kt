package com.dotpopart.app.glyph

import android.util.Log

/**
 * ポケットやかばんの中か（システムが LED を消すので、描いても見えない）を見張る（単体テストする）。
 * 画面が消えていて、近接センサーが [SETTLE_MS] ふさがったままなら、中に入っているとみなす。
 * 伏せているときと通話中も近接センサーはふさがるが、背面は見えるので除く。
 */
internal class PocketWatch {
    var inPocket = false
        private set
    private var nearSince = 0L

    fun update(now: Long, near: Boolean, screenOn: Boolean, faceDown: Boolean, inCall: Boolean) {
        val before = inPocket
        if (!near || screenOn || faceDown || inCall) {
            nearSince = 0L
            inPocket = false
        } else {
            if (nearSince == 0L) nearSince = now
            if (now - nearSince >= SETTLE_MS) inPocket = true
        }
        if (before != inPocket) Log.i("DPA", if (inPocket) "in pocket" else "out of pocket")
    }

    private companion object {
        /**
         * 手でふさいだだけでは止めない。3秒にしていたら、手に持って伏せるまでの間に4秒ほどふさがり、
         * 見えている背面が1秒あまり消えた（(4a) Pro で確かめた）。
         */
        const val SETTLE_MS = 10_000L
    }
}
