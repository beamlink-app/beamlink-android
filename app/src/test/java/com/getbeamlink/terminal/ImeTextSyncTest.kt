package com.getbeamlink.terminal

import com.termux.view.ImeTextSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** IME editable ↔ PTY 동기화: 키보드별 조합·재조합·자동수정이 같은 결과를 내야 한다. */
class ImeTextSyncTest {

    private fun ImeTextSync.Edit.assert(backspaces: Int, text: String, composing: String?) {
        assertEquals("backspaces", backspaces, this.backspaces)
        assertEquals("text", text, this.text)
        assertEquals("composing", composing, this.composing)
    }

    @Test
    fun hangulCompositionIsHeldUntilCommit() {
        val sync = ImeTextSync()
        sync.sync("ㅎ", 0, 1).assert(0, "", "ㅎ")
        sync.sync("하", 0, 1).assert(0, "", "하")
        sync.sync("한", 0, 1).assert(0, "", "한")
        // 다음 음절 조합이 시작되면 앞 음절이 확정된다.
        sync.sync("한ㄱ", 1, 2).assert(0, "한", "ㄱ")
        sync.sync("한글", 1, 2).assert(0, "", "글")
        sync.sync("한글", -1, -1).assert(0, "글", null)
    }

    @Test
    fun recomposingASentSyllableDeletesItFirst() {
        val sync = ImeTextSync()
        sync.sync("한글", -1, -1).assert(0, "한글", null)
        // 백스페이스로 IME가 확정된 "글"을 다시 조합 구간으로 잡고 "그"로 바꾼다.
        sync.sync("한그", 1, 2).assert(1, "", "그")
        sync.sync("한그", -1, -1).assert(0, "그", null)
    }

    @Test
    fun latinCompositionIsSentLiveAndAutocorrectRewrites() {
        val sync = ImeTextSync()
        sync.sync("hel", 0, 3).assert(0, "hel", null)
        sync.sync("hello", 0, 5).assert(0, "lo", null)
        sync.sync("Hello ", -1, -1).assert(5, "Hello ", null)
    }

    @Test
    fun deletesCountCodePointsNotUtf16Units() {
        val sync = ImeTextSync()
        sync.sync("a😀", -1, -1).assert(0, "a😀", null)
        sync.sync("a", -1, -1).assert(1, "", null)
    }

    @Test
    fun acknowledgeRecordsWithoutEmitting() {
        val sync = ImeTextSync()
        sync.sync("abc", -1, -1)
        // 키 이벤트로 이미 지운 글자를 editable에서도 뺐다면 다시 보내지 않는다.
        sync.acknowledge("ab", -1, -1)
        sync.sync("abd", -1, -1).assert(0, "d", null)
    }

    @Test
    fun resetStartsFromAnEmptyEditable() {
        val sync = ImeTextSync()
        sync.sync("ls\n", -1, -1)
        sync.reset()
        assertEquals(0, sync.sentLength())
        val edit = sync.sync("pwd", -1, -1)
        edit.assert(0, "pwd", null)
        assertNull(edit.composing)
    }

    @Test
    fun kanaCompositionIsHeldLikeHangul() {
        val sync = ImeTextSync()
        sync.sync("か", 0, 1).assert(0, "", "か")
        sync.sync("漢", -1, -1).assert(0, "漢", null)
    }
}
