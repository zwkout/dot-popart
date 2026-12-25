package com.dotpopart.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** [SlideOverlay] を指で動かしている間の位置と、離したときの判定（単体テストする）。progress は開いている度合い（0〜1）。 */
internal class SlideDrag {
    /** 指で動かしている間は true。true の間はプレビューの描き直しが止まるので、離したら必ず false に戻す。 */
    var active by mutableStateOf(false)
        private set

    /**
     * 指で動かしている間の位置。progress への反映は次のコマまで遅れるので、同じコマで続けて動かしても
     * 前の分を取りこぼさないよう、手元で先に覚えておく。
     */
    private var pos = 0f

    /** 指の移動（閉じる向きを正とした px）で動かし、新しい位置を返す。[extent] は面の大きさ（px）。 */
    fun move(closingPx: Float, extent: Float, progress: Float): Float {
        val from = if (active) pos else progress
        active = true
        pos = (from - closingPx / extent).coerceIn(0f, 1f)
        return pos
    }

    /** 指を離したとき（閉じる向きを正とした速さ px/s）。閉じるなら true、開いた位置に戻すなら false。 */
    fun release(closingVelocity: Float, progress: Float): Boolean {
        val at = if (active) pos else progress
        active = false
        return closingVelocity > FLING_PX_PER_SEC || (closingVelocity > -FLING_PX_PER_SEC && at < 0.6f)
    }

    /**
     * シートの中身から指を離したとき、中身を流さずにシートを動かす（[release] する）なら true。
     * 引いてから開いた位置まで戻して離したときは false だが、引いている状態は終える
     * （終えないと、プレビューが全部止まったままになる）。
     */
    fun takesFling(progress: Float): Boolean {
        if (progress < 1f) return true
        active = false
        return false
    }

    /** 引いている状態を終える（引いている途中で、戻るボタンなどで閉じたとき）。 */
    fun cancel() {
        active = false
    }

    private companion object {
        /** これより速く払ったら、動かした量にかかわらず閉じる／戻す。 */
        const val FLING_PX_PER_SEC = 1200f
    }
}
