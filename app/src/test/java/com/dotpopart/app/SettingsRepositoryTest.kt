package com.dotpopart.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dotpopart.app.data.AppSettings
import com.dotpopart.app.data.ButtonAction
import com.dotpopart.app.data.RotationInterval
import com.dotpopart.app.data.RotationOrder
import com.dotpopart.app.data.SettingsRepository
import com.dotpopart.app.data.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** 設定の読み書き。キーと既定値は docs/spec.md の 5.1。 */
class SettingsRepositoryTest {
    /** ファイルに書かない DataStore。1回の書き込みごとに、保存された中身を [writes] に残す。 */
    private class MemoryStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        val writes = ArrayList<Preferences>()
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also {
                state.value = it
                writes.add(it)
            }
    }

    private fun read(store: DataStore<Preferences>) = runBlocking { SettingsRepository(store).settings.first() }

    private fun broken(e: Exception) = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw e }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = throw e
    }

    /** 何も保存していなければ、AppSettings の既定値と同じ（既定値を2か所に書かない。docs/review.md の R2-6）。 */
    @Test
    fun emptyStoreGivesDefaults() {
        assertEquals(AppSettings(), read(MemoryStore()))
    }

    @Test
    fun readsStoredKeys() {
        val s = read(
            MemoryStore(
                preferencesOf(
                    stringPreferencesKey("activeToy") to "sand",
                    intPreferencesKey("brightness") to 9,
                    stringPreferencesKey("theme") to "light",
                    stringPreferencesKey("rotation.interval") to "flip",
                    stringPreferencesKey("rotation.order") to "random",
                    stringPreferencesKey("ops.buttonAction") to "act",
                    floatPreferencesKey("toy.sand.mode") to 1f,
                    floatPreferencesKey("toy.pong.balls") to 4f,
                    floatPreferencesKey("toy.broken") to 4f,
                    booleanPreferencesKey("appCue.maps") to true,
                    booleanPreferencesKey("appCue.lens") to false,
                ),
            ),
        )
        assertEquals("sand", s.activeToy)
        assertEquals(3, s.brightness) // 0〜3 に収める
        assertEquals(ThemeMode.LIGHT, s.theme)
        assertEquals(RotationInterval.FLIP, s.rotationInterval)
        assertEquals(RotationOrder.RANDOM, s.rotationOrder)
        assertEquals(ButtonAction.ACT, s.buttonAction)
        assertEquals(mapOf("sand" to mapOf("mode" to 1f), "pong" to mapOf("balls" to 4f)), s.toyParams)
        assertEquals(mapOf("maps" to true, "lens" to false), s.appCue)
    }

    /** 読み出しの失敗（IOException）では落とさず、既定値を流す（docs/review.md の 1）。ほかの例外は隠さない。 */
    @Test
    fun readFailureFallsBackToDefaults() {
        assertEquals(AppSettings(), read(broken(IOException("disk"))))
        assertThrows(IllegalStateException::class.java) { read(broken(IllegalStateException("bug"))) }
    }

    /** ✓ は、おもちゃ・設定値・明るさを1回で書く（docs/review.md の R2-2）。 */
    @Test
    fun applyToyWritesEverythingAtOnce() = runBlocking {
        val store = MemoryStore()
        val repo = SettingsRepository(store)
        repo.applyToy("sand", mapOf("mode" to 1f), brightness = 3)
        assertEquals(1, store.writes.size)
        val s = repo.settings.first()
        assertEquals(AppSettings(activeToy = "sand", brightness = 3, toyParams = mapOf("sand" to mapOf("mode" to 1f))), s)
        // 明るさを渡さなければ変えない（サービスが「次へ」で切り替えたとき）
        repo.applyToy("life", emptyMap())
        assertEquals(s.copy(activeToy = "life"), repo.settings.first())
    }

    /** ローテーションの切り替えも1回で書く。✓ の割り込みでは、順番の続き（cursor）を変えない。 */
    @Test
    fun rotateToMovesTheCursor() = runBlocking {
        val store = MemoryStore()
        val repo = SettingsRepository(store)
        repo.rotateTo("life", 5_000L)
        assertEquals(1, store.writes.size)
        repo.applyToy("maze", emptyMap())
        val s = repo.settings.first()
        assertEquals(listOf("maze", "life", 5_000L), listOf(s.activeToy, s.rotationCursor, s.rotationLastSwitch))
    }

    /** 画面に反映される前に続けて押しても、前の変更を消さない（docs/review.md の R3-5）。 */
    @Test
    fun togglingKeepsEarlierChanges() = runBlocking {
        val repo = SettingsRepository(MemoryStore())
        repo.toggleRotationToy("pong")
        repo.toggleRotationToy("life")
        repo.toggleRotationToy("globe")
        repo.toggleRotationToy("life")
        assertEquals(setOf("pong", "globe"), repo.settings.first().rotationToys)
    }
}
