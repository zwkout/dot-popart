package com.dotpopart.app

import androidx.compose.runtime.saveable.SaverScope
import com.dotpopart.app.ui.screens.SheetDraft
import com.dotpopart.engine.ToyCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Serializable

/** 設定シートで編集中の値が、画面の作り直しをまたいで残る。 */
class SheetDraftTest {
    private fun save(d: SheetDraft?) = with(SheetDraft.Saver) { SaverScope { it is Serializable }.save(d) }

    @Test
    fun editedValuesSurviveRecreation() {
        val def = ToyCatalog["pong"]!!
        val draft = SheetDraft(def, emptyMap(), 1)
        draft.params = draft.params + ("balls" to 5f)
        draft.brightness = 3
        val saved = save(draft)!!
        assertTrue(saved is Serializable && saved.all { it is Serializable }) // Bundle に入る型だけ
        val restored = SheetDraft.Saver.restore(saved)!!
        assertEquals(def, restored.def)
        assertEquals(5f, restored.params["balls"])
        assertEquals(3, restored.brightness)
    }

    @Test
    fun closedSheetSavesNothing() = assertNull(save(null))
}
