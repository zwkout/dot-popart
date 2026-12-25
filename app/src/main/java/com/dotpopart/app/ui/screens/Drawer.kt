package com.dotpopart.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dotpopart.app.data.AppSettings
import com.dotpopart.app.device.DeviceInfo
import com.dotpopart.app.ui.PreviewEngine
import com.dotpopart.app.ui.components.DotIcon
import com.dotpopart.app.ui.components.DotIcons
import com.dotpopart.app.ui.components.MatrixWindow
import com.dotpopart.app.ui.components.tap
import com.dotpopart.app.ui.theme.DotFonts
import com.dotpopart.app.ui.theme.LocalDot
import com.dotpopart.engine.Geo
import com.dotpopart.engine.ToyCatalog

enum class Screen(val title: String) {
    TOYS("Dot=PopArt"),
    ROTATION("ローテーション"),
    APP_LINK("アプリ連動"),
    GLYPH("Glyph設定"),
    ABOUT("このアプリについて"),
    LICENSES("オープンソースライセンス"),
}

private class MenuItem(val screen: Screen, val label: String, val icon: String)

private val MENU = listOf(
    MenuItem(Screen.TOYS, "Toys", DotIcons.GRID),
    MenuItem(Screen.ROTATION, "ローテーション", DotIcons.ROTATE),
    MenuItem(Screen.APP_LINK, "アプリ連動", DotIcons.LINK),
    MenuItem(Screen.GLYPH, "Glyph設定", DotIcons.SUN_SMALL),
    MenuItem(Screen.ABOUT, "このアプリについて", DotIcons.INFO),
)

@Composable
fun Drawer(
    s: AppSettings,
    screen: Screen,
    lit: Boolean,
    geo: Geo,
    engine: PreviewEngine,
    topInset: Dp,
    bottomInset: Dp,
    onClose: () -> Unit,
    onGo: (Screen) -> Unit,
    onLight: (Boolean) -> Unit,
) {
    val c = LocalDot.current
    val shape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
    Column(
        Modifier
            .width(308.dp)
            .fillMaxHeight()
            .clip(shape)
            .background(c.panel)
            .border(1.dp, c.border, shape)
            .pointerInput(Unit) { detectTapGestures { } } // メニューの中のタップを暗幕に通さない
            .padding(start = 12.dp, end = 12.dp, top = 12.dp + topInset, bottom = 20.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Dot=PopArt", style = TextStyle(fontFamily = DotFonts.doto, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 28.sp, letterSpacing = 0.01.em()), color = c.text)
                Text("GLYPH TOYS · ${DeviceInfo.displayName}", style = TextStyle(fontFamily = DotFonts.mono, fontSize = 10.sp, letterSpacing = 0.12.em()), color = c.text4)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).tap("メニューを閉じる", onClick = onClose), contentAlignment = Alignment.Center) {
                DotIcon(DotIcons.CLOSE, 20.dp, c.text3)
            }
        }

        // NOW ON MATRIX：点灯中のおもちゃ。背面に出ていないときは、そうと分かるようにする
        val active = ToyCatalog[s.activeToy] ?: ToyCatalog.default
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(20.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val frame = engine.frame("L:${active.id}", active, s.paramsOf(active.id), geo)
            MatrixWindow(frame, geo, engine, 64.dp, 54.dp, 1f, 0.4f, 3f, s.brightness)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(if (lit) c.accent else c.offKnob, CircleShape))
                    Text(if (lit) "NOW ON MATRIX" else "NOT ON MATRIX", style = TextStyle(fontFamily = DotFonts.mono, fontSize = 10.sp, letterSpacing = 0.1.em()), color = c.text3)
                }
                Text(active.en, style = TextStyle(fontFamily = DotFonts.doto, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 22.sp), color = c.text)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (m in MENU) {
                val sel = m.screen == screen || (m.screen == Screen.ABOUT && screen == Screen.LICENSES)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (sel) c.selRow else Color.Transparent)
                        .tap(m.label) { onGo(m.screen) }
                        .semantics { selected = sel }
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(3.dp, 24.dp).background(if (sel) c.accent else Color.Transparent, RoundedCornerShape(2.dp)))
                    DotIcon(m.icon, 20.dp, if (sel) c.text else c.text2, stroke = 1.8f)
                    Text(m.label, Modifier.weight(1f), style = TextStyle(fontFamily = DotFonts.sans, fontWeight = FontWeight.Medium, fontSize = 14.sp), color = if (sel) c.text else c.text2)
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // テーマは月（ダーク）と太陽（ライト）のアイコンだけで選ぶ
        Row(
            Modifier.fillMaxWidth().selectableGroup().background(c.track, RoundedCornerShape(14.dp)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for ((light, icon, label) in listOf(Triple(false, DotIcons.MOON, "ダークモード"), Triple(true, DotIcons.SUN, "ライトモード"))) {
                val sel = c.light == light
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) c.inv else Color.Transparent)
                        .tap(label, Role.RadioButton, state = sel) { onLight(light) },
                    contentAlignment = Alignment.Center,
                ) {
                    DotIcon(icon, 20.dp, if (sel) c.invText else c.text3, stroke = 1.8f)
                }
            }
        }
    }
}
