package com.dotpopart.app.glyph

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import com.dotpopart.app.data.AppCueTarget
import com.dotpopart.app.data.AppCueTargets
import com.dotpopart.app.data.AppSettings
import com.dotpopart.engine.Geo
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * アプリ連動（docs/app-cue.md）。対象アプリを開いている間だけ、おもちゃの代わりにそのアプリのアニメーションを出す。
 *
 * - 前面のアプリは UsageStatsManager の画面遷移のイベントで調べる（「使用状況へのアクセス」が要る）。
 *   対象アプリの RESUMED で開いた、前面にある対象アプリの画面の PAUSED/STOPPED（0.7秒待つ）かほかのアプリの RESUMED で閉じたとみなす。
 *   見るのはどのアプリが前面に来たかだけで、使用時間などは読まないし、保存もしない。
 * - IDLE →（開いた）→ START →（伸びきった）→ USE →（閉じた）→ END → IDLE。
 *   START の途中で閉じたら END を、END の途中で同じアプリを開いたら START を、それぞれ頭から再生する。
 *   対象アプリ A から B へ直接切り替わったときは、A の END を最後まで再生してから B の START を始める。
 *   アプリのスイッチをオフにしたときも、閉じたときと同じく END を再生する。
 * - END には USE を何秒続けたか（u0）を渡す（USE の間も動くものは、止まった位置から END を始める）。
 * - マップのように方位を使うアニメーションの間だけ、方位センサー（[CueCompass]）を動かす。
 * - vwfndr のように端末の向きで回すアニメーションは、重力で縦持ち・横持ち・逆さまを決め、向きが変わったら
 *   アニメーションをふわっと消して、新しい向きでふわっと出し直す（vwfndr のアプリの画面の十字と同じ）。
 * - 重ね方：おもちゃのコマに倍率を掛けたあと、アニメーションの値と大きいほうを取る。
 * ループのスレッドだけから呼ぶ。
 */
class AppCue(private val context: Context) {
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private val event = UsageEvents.Event()

    private val foreground = ForegroundTracker()
    private var permitted = false
    private var permCheckedAt = 0L

    private val flow = CueFlow {
        // 開いたときにもう横持ちなら、はじめから横向きで出す
        turnNow = turnTarget
        turnLevel = 1.0
        turnDark = 0.0
    }

    private val compass = CueCompass(context)

    /** 13×13 のマップの矢印の向き（0〜7）。境目で行ったり来たりしないよう、手元で覚えておく。 */
    private var navDir = -1
    private var smoothX = 0.0
    private var smoothY = -1.0

    /** 絵を回す角度の目標（縦持ち 0、横持ち ±90、逆さま 180）と、今描いている角度。 */
    private var turnTarget = 0.0
    private var turnNow = 0.0

    /** 向きを変えるときに、アニメーションをどこまで出しているか（1 で出しきり、0 で消えている）。 */
    private var turnLevel = 1.0

    /** 消えきったあと、出し直すまで暗いままにしておく残りの秒。 */
    private var turnDark = 0.0

    /** アニメーションを出しているか（IDLE 以外）。出している間はおもちゃの振動を止める。 */
    val visible: Boolean get() = flow.visible

    val state: String get() = flow.state

    /**
     * おもちゃのコマ [frame] にアニメーションを重ねる。[now] は elapsedRealtime、[dt] は前の刻みからの秒、
     * ([ax], [ay]) は端末の座標の重力（m/s²）。
     */
    fun apply(frame: FloatArray, geo: Geo, s: AppSettings, now: Long, dt: Double, ax: Float, ay: Float) {
        orient(ax, ay)
        val want = desired(s, now)
        // 開いてすぐ閉じたときは、START を出してから、次の刻みで END に移る
        val blip = foreground.takeOpened()?.takeIf { forced == null && s.appCueOn(it.id) }
        flow.advance(want ?: blip, want, geo, dt)
        val a = flow.anim ?: return
        val animFrame = flow.frame
        val turnMul = if (a.turnsWithDevice) stepTurn(dt) else 1f
        if (a.turnsWithDevice) a.turn = turnNow
        if (flow.visible && a.usesHeading) {
            compass.start()
            a.heading = headingFor(geo)
        } else {
            compass.stop()
        }
        val mul: Float
        when (flow.phase) {
            CueFlow.Phase.IDLE -> return
            CueFlow.Phase.START -> {
                val p = (flow.elapsed / a.startSeconds).coerceIn(0.0, 1.0)
                a.start(p, animFrame)
                mul = a.toyMulStart(p)
            }
            CueFlow.Phase.USE -> {
                a.use(flow.elapsed, animFrame)
                mul = 0f
            }
            CueFlow.Phase.END -> {
                val p = (flow.elapsed / a.endSeconds).coerceIn(0.0, 1.0)
                a.end(p, flow.u0, animFrame)
                mul = a.toyMulEnd(p)
            }
        }
        if (turnMul < 1f) for (i in animFrame.indices) animFrame[i] *= turnMul
        for (i in frame.indices) frame[i] = maxOf(frame[i] * mul, animFrame[i])
    }

    /**
     * 重力から、絵をどちらに立てるか（縦持ち 0、横持ち ±90、逆さま 180）を決める。いちばん近い向きに合わせるが、
     * 今の向きから 45 + [TURN_HYSTERESIS_DEG]° を超えて倒れるまでは切り替えない。平らに置いているときは今のまま。
     * 背面から見ると、画面側から見た回し方と逆に見えるので、絵は端末と同じ向きに回すとまっすぐ立って見える。
     */
    private fun orient(ax: Float, ay: Float) {
        if (ax * ax + ay * ay < FLAT_G2) return
        val want = -Math.toDegrees(atan2(ax.toDouble(), ay.toDouble()))
        if (abs(wrap(want - turnTarget)) <= 45 + TURN_HYSTERESIS_DEG) return
        turnTarget = wrap(Math.round(want / 90) * 90.0)
        if (flow.visible) Log.i("DPA", "cue turn ${turnTarget.toInt()}")
    }

    /**
     * 向きが変わったら、アニメーションを [TURN_FADE_OUT_SEC] 秒でふわっと消し、消えきったところで新しい向きに替えて、
     * [TURN_DARK_SEC] 秒暗いままにしてから、[TURN_FADE_IN_SEC] 秒でふわっと出し直す。回っている途中の絵は出さない。
     * 十字は 180° 回すと同じ形だが、逆さまにしたときも向きが変わったと分かるよう、同じく一度消す。
     * 消えている途中で元の向きに戻したときは、替えずにそのまま出し直す。
     * アニメーションのコマに掛ける倍率を返す。
     */
    private fun stepTurn(dt: Double): Float {
        if (turnNow != turnTarget) {
            turnLevel -= dt / TURN_FADE_OUT_SEC
            if (turnLevel <= 0) {
                turnLevel = 0.0
                turnNow = turnTarget
                turnDark = TURN_DARK_SEC
            }
        } else if (turnDark > 0) {
            turnDark -= dt
        } else {
            turnLevel = minOf(1.0, turnLevel + dt / TURN_FADE_IN_SEC)
        }
        // 両端をなだらかにする（smoothstep）
        return (turnLevel * turnLevel * (3 - 2 * turnLevel)).toFloat()
    }

    /** 角度を -180〜180 に収める。 */
    private fun wrap(a: Double): Double {
        val m = ((a % 360) + 360) % 360
        return if (m > 180) m - 360 else m
    }

    /**
     * 画面を上にして置いている間など、描かない間はセンサーを止める。
     * 前面のアプリの読み出しも最初からにする。再開して最初の読み出しは、置いていた間のイベントをまとめて読むので、
     * 置いている間に開いて閉じた対象アプリで、持ち上げた直後に START→END が空打ちされるのを防ぐ（初回と同じ扱い）。
     */
    fun pause() {
        compass.stop()
        // 再開したらすぐに読む（読むまでの間、前面のアプリが分からず、開いているアプリの END が出てしまうため）
        foreground.restart()
    }

    /**
     * アニメーションに渡す方位。13×13 は 8 方向に縛るので、今の向きから ±(22.5 + 5)° を超えたら切り替える。
     * 25×25 はなめらかに回すので、向きを少しずつ追わせる（センサーのふらつきを抑える）。
     */
    private fun headingFor(geo: Geo): Double {
        val h = compass.heading
        if (!geo.big) {
            val diff = if (navDir < 0) null else ((h - navDir * 45 + 540) % 360) - 180
            if (diff == null || abs(diff) > NAV_SWITCH_DEG) navDir = Math.floorMod(Math.round(h / 45).toInt(), 8)
            return navDir * 45.0
        }
        val t = Math.toRadians(h)
        smoothX += (sin(t) - smoothX) * NAV_SMOOTH
        smoothY += (-cos(t) - smoothY) * NAV_SMOOTH
        return (Math.toDegrees(atan2(smoothX, -smoothY)) + 360) % 360
    }

    /** 今出したいアプリ（なければ null）。 */
    private fun desired(s: AppSettings, now: Long): AppCueTarget? {
        forced?.let { return if (it) AppCueTargets.byId(forcedApp) ?: AppCueTargets.byId("vwfndr") else null }
        val anyOn = AppCueTargets.all.any { s.appCueOn(it.id) }
        poll(anyOn, now)
        return AppCueTargets.ofPackage(foreground.packageAt(System.currentTimeMillis()))?.takeIf { s.appCueOn(it.id) }
    }

    /** 前面のアプリを調べる。イベントの読み方は [ForegroundTracker]。 */
    private fun poll(enabled: Boolean, now: Long) {
        if (!enabled) {
            foreground.reset()
            return
        }
        if (!foreground.due(now)) return
        if (permCheckedAt == 0L || now - permCheckedAt >= PERM_CHECK_MS) {
            permitted = hasAccess(context)
            permCheckedAt = now
        }
        if (!permitted) {
            foreground.reset()
            return
        }
        val end = System.currentTimeMillis()
        val events = runCatching { usage.queryEvents(foreground.beginFor(end), end) }.getOrNull() ?: return
        foreground.read(end) { e ->
            if (!events.getNextEvent(event)) return@read false
            e.packageName = event.packageName
            e.className = event.className
            e.timeStamp = event.timeStamp
            e.kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> ScreenEvent.Kind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> ScreenEvent.Kind.CLOSED
                else -> ScreenEvent.Kind.OTHER
            }
            true
        }
    }

    companion object {
        /** デバッグ用：null でなければ、前面のアプリに関係なく [forcedApp] を出す（true）／消す（false）。 */
        @Volatile var forced: Boolean? = null

        /** デバッグ用：[forced] で出すアプリの id（なければ vwfndr）。 */
        @Volatile var forcedApp: String? = null

        private const val NAV_SWITCH_DEG = 22.5 + 5
        private const val NAV_SMOOTH = 0.35

        /** 重力の画面に沿った成分がこれより小さい（平らに置いている）ときは、縦横を決めない（(m/s²)²）。 */
        private const val FLAT_G2 = 4f * 4f

        /** 向きの境目（45°）を越えてから、さらに何度倒れたら切り替えるか。 */
        private const val TURN_HYSTERESIS_DEG = 10.0

        /** 向きを変えるときに、アニメーションを消す秒、暗いままにする秒、出し直す秒。 */
        private const val TURN_FADE_OUT_SEC = 0.15
        private const val TURN_DARK_SEC = 0.4
        private const val TURN_FADE_IN_SEC = 0.25

        private const val PERM_CHECK_MS = 5_000L

        /** 「使用状況へのアクセス」が許可されているか。 */
        fun hasAccess(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            if (mode == AppOpsManager.MODE_DEFAULT) {
                return context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
            }
            return mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
