package com.nova.downloader

import com.nova.downloader.core.model.LibraryFilter
import com.nova.downloader.feature.library.LibraryEmptyState
import com.nova.downloader.feature.library.libraryEmptyState
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryEmptyStateTest {

    @Test
    fun `visible rows mean no empty state`() {
        assertEquals(
            LibraryEmptyState.NONE,
            libraryEmptyState(
                allCount = 3,
                visibleCount = 1,
                query = "",
                filter = LibraryFilter.ALL
            )
        )
    }

    @Test
    fun `a blank library is the library state even while filtering`() {
        assertEquals(
            LibraryEmptyState.LIBRARY,
            libraryEmptyState(
                allCount = 0,
                visibleCount = 0,
                query = "",
                filter = LibraryFilter.VIDEOS
            )
        )
    }

    @Test
    fun `a query miss is a search state`() {
        assertEquals(
            LibraryEmptyState.SEARCH,
            libraryEmptyState(
                allCount = 3,
                visibleCount = 0,
                query = "zzz",
                filter = LibraryFilter.ALL
            )
        )
    }

    @Test
    fun `a blank query with an empty type filter names the filter`() {
        assertEquals(
            LibraryEmptyState.FILTER_VIDEOS,
            libraryEmptyState(
                allCount = 1,
                visibleCount = 0,
                query = "",
                filter = LibraryFilter.VIDEOS
            )
        )
        assertEquals(
            LibraryEmptyState.FILTER_AUDIO,
            libraryEmptyState(
                allCount = 1,
                visibleCount = 0,
                query = "",
                filter = LibraryFilter.AUDIO
            )
        )
    }

    @Test
    fun `a query wins over the filter`() {
        assertEquals(
            LibraryEmptyState.SEARCH,
            libraryEmptyState(
                allCount = 1,
                visibleCount = 0,
                query = "zzz",
                filter = LibraryFilter.VIDEOS
            )
        )
    }
}
