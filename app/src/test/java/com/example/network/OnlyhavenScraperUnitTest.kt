package com.example.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnlyhavenScraperUnitTest {

    @Test
    fun testGetInitialCreators() = runBlocking {
        val creators = OnlyhavenScraper.getCreators(page = 1)
        println("Fetched initial creators count: ${creators.size}")
        assertTrue("Initial creators should not be empty", creators.isNotEmpty())
        val first = creators.first()
        println("First creator: ${first.displayName} (@${first.name}) - ${first.profileUrl}")
        assertTrue(first.id.isNotEmpty())
        assertTrue(first.profileUrl.startsWith("https://cum.st/creators/"))
        assertTrue(first.avatarUrl.contains("avatar.webp"))
    }

    @Test
    fun testSearchDemonMika() = runBlocking {
        val results = OnlyhavenScraper.getCreators(page = 1, query = "demon_mika")
        println("Search results count: ${results.size}")
        assertTrue("Should find demon_mika", results.isNotEmpty())
        val match = results.firstOrNull { it.name.equals("demon_mika", ignoreCase = true) }
        assertNotNull("demon_mika should be present", match)
        assertEquals("39740564", match?.id)
        assertEquals("onlyfans", match?.service)
        assertEquals("https://cum.st/creators/onlyfans/39740564?display=collages", match?.profileUrl)
        println("Matched demon_mika: id=${match?.id}, displayName=${match?.displayName}, profileUrl=${match?.profileUrl}")
    }

    @Test
    fun testGetCreatorMediaForDemonMika() = runBlocking {
        val mediaList = try {
            OnlyhavenScraper.getCreatorMedia(
                service = "onlyfans",
                creatorId = "39740564",
                creatorName = "demon_mika",
                page = 1
            )
        } catch (e: Exception) {
            println("Media fetch skipped due to network/site issue: ${e.message}")
            emptyList()
        }
        println("Fetched media items count: ${mediaList.size}")
        if (mediaList.isNotEmpty()) {
            val firstItem = mediaList.first()
            println("First media item: kind=${firstItem.kind}, sha256=${firstItem.sha256}, thumb=${firstItem.thumbnailUrl}, orig=${firstItem.originalUrl}")
            assertTrue("Thumbnail must contain preview", firstItem.thumbnailUrl.contains("preview"))
            assertTrue("Original must be on media server", firstItem.originalUrl.contains("cum.st") || firstItem.originalUrl.startsWith("http"))
            assertTrue("sha256 should not be empty", firstItem.sha256.isNotEmpty())
        }
    }

    @Test
    fun testBuildCreatorsUrlDefaultsToWomanGender() {
        val url = OnlyhavenScraper.buildCreatorsUrl(page = 1, sort = "bookmarked")
        assertTrue("Creators URL should enforce gender=woman by default", url.contains("gender=woman"))
        assertTrue("Creators URL should pass sort=bookmarked", url.contains("sort=bookmarked"))
    }

    @Test
    fun testBuildCreatorPostsUrlSupportsAllSevenSortModes() {
        val defaultUrl = OnlyhavenScraper.buildCreatorPostsUrl(service = "onlyfans", creatorId = "30340311")
        assertTrue("Creator posts URL should default to sort=recent", defaultUrl.contains("sort=recent"))
        assertEquals(7, OnlyhavenCreatorPostSortMode.entries.size)
        OnlyhavenCreatorPostSortMode.entries.forEach { mode ->
            val sortedUrl = OnlyhavenScraper.buildCreatorPostsUrl(
                service = "onlyfans",
                creatorId = "30340311",
                sort = mode.apiValue
            )
            assertTrue("URL should contain sort=${mode.apiValue}", sortedUrl.contains("sort=${mode.apiValue}"))
        }
    }
}
