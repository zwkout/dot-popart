package com.dotpopart.app.glyph

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log

/**
 * システムのポケット判定（Nothing の設定値 glyph_pocket_mode_state）を見張る。1 の間、システムは LED を消している。
 * 自分で近接センサーの秒数を数えると、システムが消す時（(4a) Pro で約4.5秒）とずれて、光り直すときに
 * ふわっと出したり、いきなり出たりした。公開されていない値なので、読めなければポケットの中ではないとみなす。
 * [start] を呼んだスレッドに [onChanged] を届ける。
 */
internal class SystemPocket(context: Context, private val onChanged: () -> Unit) {
    private val resolver = context.contentResolver
    private var observer: ContentObserver? = null

    var inPocket = false
        private set

    fun start() {
        if (observer != null) return
        val o = object : ContentObserver(Handler(Looper.myLooper()!!)) {
            override fun onChange(selfChange: Boolean) {
                val before = inPocket
                inPocket = read()
                if (before == inPocket) return
                Log.i(TAG, if (inPocket) "in pocket" else "out of pocket")
                onChanged()
            }
        }
        observer = o
        runCatching { resolver.registerContentObserver(Settings.Global.getUriFor(KEY), false, o) }
            .onFailure { Log.w(TAG, "pocket state not observable: ${it.message}") }
        inPocket = read()
    }

    fun stop() {
        observer?.let { resolver.unregisterContentObserver(it) }
        observer = null
        inPocket = false
    }

    private fun read(): Boolean = runCatching { Settings.Global.getInt(resolver, KEY) == 1 }
        .getOrElse {
            Log.w(TAG, "pocket state not readable: ${it.message}")
            false
        }

    private companion object {
        const val TAG = "DPA"
        const val KEY = "glyph_pocket_mode_state"
    }
}
