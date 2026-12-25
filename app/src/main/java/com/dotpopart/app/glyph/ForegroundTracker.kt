package com.dotpopart.app.glyph

import com.dotpopart.app.data.AppCueTarget
import com.dotpopart.app.data.AppCueTargets

/** 画面遷移のイベント1件。読むたびに作らず、使い回す。 */
internal class ScreenEvent {
    enum class Kind { RESUMED, CLOSED, OTHER }

    var packageName: String? = null
    var className: String? = null
    var timeStamp = 0L

    /** CLOSED は PAUSED と STOPPED。 */
    var kind = Kind.OTHER
}

/**
 * 画面遷移のイベントから、前面のアプリを調べる（イベントの読み出しは [AppCue] が行う。単体テストする）。
 *
 * イベントは、時刻をつけられてから少し遅れて読めるようになることがある。前回の続きからだけ読むと、
 * 遅れて届いたものを取りこぼすので、確定した時点（[settledAt]、今の [SETTLE_MS] 前）の状態から、
 * それより後のイベントを毎回読み直す。
 * 開いてすぐ閉じた（2回の読み出しの間に開いて閉じた）ときも START を出せるよう、
 * まだ見ていない対象アプリの RESUMED があれば覚えておく（[takeOpened]）。
 *
 * 閉じたとみなすのは、前面にあるアクティビティそのものの PAUSED/STOPPED だけにする。アプリの中で画面が
 * 移るとき（Shazam の Splash → Configuration など）は、前の画面の STOPPED が次の画面の RESUMED のあとに届く。
 * また PAUSED と次の画面の RESUMED が別々の読み出しに分かれることがあるので、PAUSED/STOPPED のあと
 * [PAUSE_GRACE_MS] のあいだは開いたままとみなす（ほかのアプリの RESUMED が来れば、すぐに閉じたとみなす）。
 */
internal class ForegroundTracker {
    /** 前面のアクティビティ（「パッケージ/クラス」）。 */
    private var foreground: String? = null
    private var settled: String? = null

    /** 前面のアクティビティが PAUSED/STOPPED になったアプリと、その時刻（少しのあいだ開いたままとみなす）。 */
    private var lingerPackage: String? = null
    private var lingerAt = 0L
    private var settledAt = 0L
    private val seenOpens = HashSet<Long>()
    private var opened: AppCueTarget? = null
    private var pollAt = 0L
    private val event = ScreenEvent()

    /** 読み出す間隔（[POLL_MS]）が来たか。[now] は elapsedRealtime。 */
    fun due(now: Long): Boolean {
        if (now - pollAt < POLL_MS) return false
        pollAt = now
        return true
    }

    /** 壁時計の [end] までを読むとき、いつからのイベントを読むか。 */
    fun beginFor(end: Long): Long = if (settledAt == 0L) end - LOOKBACK_MS else settledAt

    /** [beginFor] から [end] までのイベントを読む。[nextEvent] は、次のイベントを書き込んで true を返す（なければ false）。 */
    fun read(end: Long, nextEvent: (ScreenEvent) -> Boolean) {
        val first = settledAt == 0L
        val nextSettledAt = end - SETTLE_MS
        var fg = settled
        var nextSettled = settled
        var linger: String? = null
        var lingerTime = 0L
        while (nextEvent(event)) {
            val pkg = event.packageName
            val activity = "$pkg/${event.className}"
            when (event.kind) {
                ScreenEvent.Kind.RESUMED -> {
                    fg = activity
                    linger = null
                    val t = AppCueTargets.ofPackage(pkg)
                    if (t != null && !first && seenOpens.add(event.timeStamp)) opened = t
                }
                ScreenEvent.Kind.CLOSED -> if (activity == fg) {
                    fg = null
                    linger = pkg
                    lingerTime = event.timeStamp
                }
                ScreenEvent.Kind.OTHER -> continue
            }
            if (event.timeStamp < nextSettledAt) nextSettled = fg
        }
        foreground = fg
        lingerPackage = linger
        lingerAt = lingerTime
        settled = nextSettled
        settledAt = nextSettledAt
        seenOpens.removeAll { it < nextSettledAt }
    }

    /** 壁時計の [wall] の時点で前面にあるとみなすアプリ。 */
    fun packageAt(wall: Long): String? =
        foreground?.substringBefore('/') ?: lingerPackage?.takeIf { wall - lingerAt < PAUSE_GRACE_MS }

    /** 前に呼んでから新しく開いた対象アプリ（もう閉じたものも含む）。 */
    fun takeOpened(): AppCueTarget? = opened.also { opened = null }

    /** 覚えていることを捨てる。次の読み出しは初回と同じ扱いになり、それより前に開いたアプリは [takeOpened] に出ない。 */
    fun reset() {
        foreground = null
        settled = null
        lingerPackage = null
        settledAt = 0L
        seenOpens.clear()
        opened = null
    }

    /** [reset] して、次の [due] ですぐに読む。 */
    fun restart() {
        reset()
        pollAt = 0L
    }

    private companion object {
        const val POLL_MS = 500L
        const val LOOKBACK_MS = 60 * 60_000L
        const val SETTLE_MS = 2_000L
        const val PAUSE_GRACE_MS = 700L
    }
}
