package com.dotpopart.app.glyph

import android.util.Log
import com.dotpopart.app.data.AppSettings
import com.dotpopart.app.data.ButtonAction
import com.dotpopart.app.data.Rotation
import com.dotpopart.engine.ToyCatalog

/**
 * ローテーションと Glyph ボタンで、今出すおもちゃを決める（単体テストする）。
 * 保存は非同期なので、反映されるまで手元で覚えておく。時刻はどれも壁時計のミリ秒。
 */
internal class ToyPicker(private val actions: Actions) {
    interface Actions {
        /** ローテーションの起点の時刻だけを保存する。 */
        fun markRotationStart(wall: Long)

        /** おもちゃの切り替えを保存する。 */
        fun saveSwitch(id: String, wall: Long, rotation: Boolean)

        /** 今描いているおもちゃに試し操作をする。 */
        fun act()
    }

    /** 切り替えたが、まだ設定に反映されていないおもちゃ。 */
    var pending: String? = null
        private set
    private var pendingAt = 0L
    private var rotationWriteAt = 0L

    /**
     * 今出すおもちゃの id を返す。[flipped] は伏せた瞬間か、[longPress] は Glyph ボタンが長押しされたか、
     * [shown] は今描いているおもちゃの id（切り替えのフェードアウト中は、まだ前のおもちゃ）。
     */
    fun decide(s: AppSettings, flipped: Boolean, longPress: Boolean, shown: String?, wall: Long): String {
        // 反映されたら手元の値を捨てる。途中の状態を取りこぼしたときや、書き込みが失敗したときも、しばらくしたら捨てる
        if (pending == s.activeToy || !saving(pendingAt, wall)) pending = null
        if (!saving(rotationWriteAt, wall) && Rotation.active(s)) {
            if (Rotation.needsStart(s, wall)) {
                // 初めて動いたとき・時計が戻ったときは、今を起点にする
                rotationWriteAt = wall
                actions.markRotationStart(wall)
            } else if (Rotation.due(s, wall, flipped)) {
                switchTo(Rotation.next(s), wall, rotation = true)
            }
        }
        if (longPress) {
            val def = ToyCatalog[pending ?: s.activeToy]
            if (s.buttonAction == ButtonAction.ACT && def?.action != null && def.actsOnDevice) {
                // 切り替えのフェードアウト中は、消えかけの前のおもちゃには効かせない
                if (shown == def.id) actions.act()
            } else {
                switchTo(Rotation.manualNext(s), wall, rotation = Rotation.active(s))
            }
        }
        return pending ?: s.activeToy
    }

    /**
     * [at] に始めた書き込みが、まだ反映されていないかもしれないか。時計が [at] より前に戻ったときは待たない
     * （待つと、戻した幅のぶんだけローテーションが止まる）。
     */
    private fun saving(at: Long, wall: Long): Boolean = wall - at in 0 until WRITE_GRACE_MS

    private fun switchTo(id: String, wall: Long, rotation: Boolean) {
        Log.i("DPA", "switch to $id rotation=$rotation")
        pending = id
        pendingAt = wall
        rotationWriteAt = wall
        actions.saveSwitch(id, wall, rotation)
    }

    private companion object {
        const val WRITE_GRACE_MS = 3000L
    }
}
