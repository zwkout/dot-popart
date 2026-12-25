package com.dotpopart.app.glyph

import android.util.Log
import com.dotpopart.app.data.AppCueTarget
import com.dotpopart.engine.AppCueAnim
import com.dotpopart.engine.Geo

/**
 * アプリ連動の状態の移り変わり（IDLE → START → USE → END）。決まりは [AppCue] の説明のとおり。
 * 前面のアプリの調べ方や描き方とは切り離してある（単体テストする）。
 * [onBegin] は、START を始めるたびに呼ぶ。
 */
internal class CueFlow(private val onBegin: () -> Unit = {}) {
    enum class Phase { IDLE, START, USE, END }

    var phase = Phase.IDLE
        private set

    /** 今の状態に入ってからの秒数。 */
    var elapsed = 0.0
        private set
    var target: AppCueTarget? = null
        private set
    var anim: AppCueAnim? = null
        private set

    /** [anim] のコマを描く配列。 */
    var frame = FloatArray(0)
        private set

    /** END に渡す、USE を続けた秒数。 */
    var u0 = 0.0
        private set

    /** A の END の途中で B が開いたとき、END のあとに始めるアプリ。 */
    private var next: AppCueTarget? = null

    val visible: Boolean get() = phase != Phase.IDLE

    val state: String get() = if (phase == Phase.IDLE) "idle" else "${target?.id}:${phase.name.lowercase()}"

    /** [open] は始めるアプリ（開いてすぐ閉じたものも含む）、[want] は今も開いているアプリ。 */
    fun advance(open: AppCueTarget?, want: AppCueTarget?, geo: Geo, dt: Double) {
        elapsed += dt
        when (phase) {
            Phase.IDLE -> if (open != null) begin(open, geo)
            Phase.START -> when {
                want != target -> {
                    u0 = 0.0
                    enter(Phase.END)
                }
                elapsed >= anim!!.startSeconds -> enter(Phase.USE)
            }
            Phase.USE -> if (want != target) {
                u0 = elapsed
                enter(Phase.END)
            }
            Phase.END -> when {
                open != null && open == target -> begin(open, geo)
                elapsed >= anim!!.endSeconds -> {
                    // 別の対象アプリに切り替わっていたら、END を最後まで出してから始める
                    val after = want ?: next
                    if (after != null) begin(after, geo) else enter(Phase.IDLE)
                }
                open != null -> next = open
            }
        }
    }

    private fun begin(t: AppCueTarget, geo: Geo) {
        next = null
        onBegin()
        if (t != target || anim?.geo != geo) {
            target = t
            anim = t.anim(geo)
            frame = FloatArray(geo.size)
        }
        enter(Phase.START)
    }

    private fun enter(p: Phase) {
        phase = p
        elapsed = 0.0
        Log.i("DPA", "cue $state")
    }
}
