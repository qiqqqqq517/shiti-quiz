package com.shiti.quiz.ui.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Route persistence is intentionally tested from literal legacy values, not the current encoder. */
class RouteSnapshotCompatibilityTest {
    @Test
    fun legacyRouteNamesStillDecode() {
        assertEquals(MainTab.Study, decodeRouteSnapshot("Home\u001F\u001F")?.tab)
        assertEquals(MainTab.Practice, decodeRouteSnapshot("Practice\u001Fbank-1\u001F")?.tab)
        assertEquals(MainTab.Import, decodeRouteSnapshot("Import\u001F\u001F")?.tab)
        assertEquals(MainTab.BankList, decodeRouteSnapshot("BankList\u001Fbank-2\u001F")?.tab)
        assertEquals("bank-2", decodeRouteSnapshot("BankList\u001Fbank-2\u001F")?.bankId)
        assertEquals(
            "record-1",
            decodeRouteSnapshot("RecordDetail\u001Fbank-2\u001Frecord-1")?.recordId
        )
        assertNull(decodeRouteSnapshot("Unknown\u001F\u001F"))
    }

    @Test
    fun homeRemainsThePersistedRootNameAndDecodesIntermediateStudyName() {
        val original = decodeRouteSnapshot("Home\u001F\u001F")!!
        assertEquals("Home", original.tab.name)
        assertEquals("Home\u001F\u001F", original.encode())
        assertEquals(original, decodeRouteSnapshot("Study\u001F\u001F"))
    }

    @Test
    fun fourRootsHaveTheRequiredVisibleOrder() {
        assertEquals(
            listOf("刷题", "题库", "复习", "我的"),
            MainTab.entries.filter { it.showInBottomBar }.map { it.title }
        )
    }
}
