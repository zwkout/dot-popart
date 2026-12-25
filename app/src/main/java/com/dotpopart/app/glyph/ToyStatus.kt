package com.dotpopart.app.glyph

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * おもちゃのサービスに、システムがつないでいるか。つないでいなければ、背面には何も出ていない
 * （Glyph の設定で Dot=PopArt を選んでいない、アプリを更新した直後など）。画面の「ON」の表示に使う。
 */
object ToyStatus {
    val bound = MutableStateFlow(false)
}
