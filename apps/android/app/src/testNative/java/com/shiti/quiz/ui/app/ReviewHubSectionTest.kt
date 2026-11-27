package com.shiti.quiz.ui.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewHubSectionTest {
    @Test
    fun reviewTabsExposeWrongBookFavoritesAndRecordsInOrder() {
        assertEquals(
            listOf("错题本", "收藏夹", "学习记录"),
            ReviewHubSection.entries.map { it.title }
        )
    }
}
