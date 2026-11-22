package com.example.network

import com.example.ui.util.HomeSkeletonBlueprint
import com.example.util.CloudBackupCodec
import com.example.util.VaultUiPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class XhamsterCatalogScraperTest {

    @Test
    fun `buildProfilePageUrl handles all sorts qualities pages and profile types`() {
        val pornstarBase = "https://xhamster.com/pornstars/eva-elfie"
        val creatorBase = "https://xhamster.com/creators/sweetie-fox"
        val channelBase = "https://xhamster.com/channels/brazzers"

        // All 5 sorts on page 1 with Quality ALL
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie",
            XhamsterCatalogScraper.buildProfilePageUrl(pornstarBase, XhamsterProfileSort.TRENDING, XhamsterQualityFilter.ALL, 1)
        )
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie/newest",
            XhamsterCatalogScraper.buildProfilePageUrl(pornstarBase, XhamsterProfileSort.NEWEST, XhamsterQualityFilter.ALL, 1)
        )
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie/best",
            XhamsterCatalogScraper.buildProfilePageUrl(pornstarBase, XhamsterProfileSort.BEST_VIDEOS, XhamsterQualityFilter.ALL, 1)
        )
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie/most-viewed",
            XhamsterCatalogScraper.buildProfilePageUrl(pornstarBase, XhamsterProfileSort.VIEWS, XhamsterQualityFilter.ALL, 1)
        )
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie/most-commented",
            XhamsterCatalogScraper.buildProfilePageUrl(pornstarBase, XhamsterProfileSort.COMMENTS, XhamsterQualityFilter.ALL, 1)
        )

        // All 4 qualities + pagination >= 2 across Creators and Channels
        assertEquals(
            "https://xhamster.com/creators/sweetie-fox/2?quality=720p",
            XhamsterCatalogScraper.buildProfilePageUrl(creatorBase, XhamsterProfileSort.TRENDING, XhamsterQualityFilter.Q720P, 2)
        )
        assertEquals(
            "https://xhamster.com/creators/sweetie-fox/newest/3?quality=1080p",
            XhamsterCatalogScraper.buildProfilePageUrl(creatorBase, XhamsterProfileSort.NEWEST, XhamsterQualityFilter.Q1080P, 3)
        )
        assertEquals(
            "https://xhamster.com/channels/brazzers/best/4?quality=2160p",
            XhamsterCatalogScraper.buildProfilePageUrl(channelBase, XhamsterProfileSort.BEST_VIDEOS, XhamsterQualityFilter.Q2160P, 4)
        )

        // Normalizes dirty input URLs containing previous sort/query/page segments
        assertEquals(
            "https://xhamster.com/pornstars/eva-elfie/most-viewed/2?quality=1080p",
            XhamsterCatalogScraper.buildProfilePageUrl(
                "https://www.xhamster.com/pornstars/eva-elfie/newest/5?quality=720p#top",
                XhamsterProfileSort.VIEWS,
                XhamsterQualityFilter.Q1080P,
                2
            )
        )
    }

    @Test
    fun `parseAutocompleteJson filters strictly to pornstars creators channels and ranks results`() {
        val sampleJson = """
            {
              "pornstars": [
                {
                  "name": "Eva Elfie",
                  "pageURL": "https://xhamster.com/pornstars/eva-elfie",
                  "avatar": "https://ic-nss.xhcdn.com/a/eva.jpg",
                  "videosCount": 420
                },
                {
                  "name": "Eva Elfie Duplicate",
                  "pageURL": "https://www.xhamster.com/pornstars/eva-elfie/newest",
                  "avatar": "https://ic-nss.xhcdn.com/a/eva2.jpg"
                }
              ],
              "creators": [
                {
                  "name": "Eva Studio Creator",
                  "url": "/creators/eva-studio-creator",
                  "avatarURL": "https://ic-nss.xhcdn.com/a/creator.jpg",
                  "videos": 85
                }
              ],
              "channels": [
                {
                  "name": "Best of Eva Elfie",
                  "url": "https://xhamster.com/channels/best-of-eva-elfie",
                  "logo": "https://ic-nss.xhcdn.com/a/channel.jpg"
                }
              ],
              "categories": [
                {
                  "name": "Eva Tag Category",
                  "url": "https://xhamster.com/categories/eva-tag",
                  "type": "category"
                }
              ],
              "tags": [
                {
                  "name": "Eva Tag",
                  "url": "https://xhamster.com/tags/eva",
                  "type": "tag"
                }
              ]
            }
        """.trimIndent()

        val parsed = XhamsterCatalogScraper.parseAutocompleteJson(sampleJson)
        assertEquals(3, parsed.size)
        assertTrue(parsed.any { it.profileUrl == "https://xhamster.com/pornstars/eva-elfie" && it.badgeType == "Pornstar" })
        assertTrue(parsed.any { it.profileUrl == "https://xhamster.com/creators/eva-studio-creator" && it.badgeType == "Creator" })
        assertTrue(parsed.any { it.profileUrl == "https://xhamster.com/channels/best-of-eva-elfie" && it.badgeType == "Channel" })
        assertFalse(parsed.any { it.profileUrl.contains("/categories/") || it.profileUrl.contains("/tags/") })

        val ranked = XhamsterCatalogScraper.rankSearchResults(parsed.reversed(), "Eva Elfie")
        assertEquals("Eva Elfie", ranked.first().name)
        assertEquals("Best of Eva Elfie", ranked[1].name)
        assertEquals("Eva Studio Creator", ranked[2].name)
    }

    @Test
    fun `parseProfileFeedFromHtml parses window initials preserving server order and pagination`() {
        val sampleHtml = """
            <!doctype html>
            <html>
            <head><title>Eva Elfie Porn Videos</title></head>
            <body>
            <script>
            window.initials = {
              "entity": {
                "name": "Eva Elfie",
                "avatarURL": "https://ic-nss.xhcdn.com/a/eva-avatar.jpg",
                "videosCount": 310,
                "subscribers": 950000
              },
              "pagesCategoryComponent": {
                "videoListProps": {
                  "videoThumbProps": [
                    {
                      "id": "xh101",
                      "title": "First Server Ordered Scene",
                      "pageURL": "https://xhamster.com/videos/first-scene-xh101",
                      "thumbURL": "https://thumb-p1.xhcdn.com/first.jpg",
                      "duration": 915,
                      "views": 1250000,
                      "isUHD": true,
                      "created": 1735689600
                    },
                    {
                      "id": "xh202",
                      "title": "Second Server Ordered Scene",
                      "pageURL": "/videos/second-scene-xh202",
                      "thumbURL": "https://thumb-p1.xhcdn.com/second.jpg",
                      "duration": 3665,
                      "views": 48200,
                      "isHD": true,
                      "created": 1735603200
                    }
                  ]
                },
                "paginationProps": {
                  "maxPages": 4
                }
              }
            };
            </script>
            </body>
            </html>
        """.trimIndent()

        val feed = XhamsterCatalogScraper.parseProfileFeedFromHtml(
            html = sampleHtml,
            fallbackName = "Eva Elfie",
            canonicalProfileUrl = "https://xhamster.com/pornstars/eva-elfie",
            currentPage = 1
        )

        assertTrue(feed.hasNextPage)
        assertEquals("Eva Elfie", feed.profileDetails?.name)
        assertEquals("https://ic-nss.xhcdn.com/a/eva-avatar.jpg", feed.profileDetails?.avatarUrl)
        assertEquals(2, feed.items.size)
        assertEquals("xh101", feed.items[0].id)
        assertEquals("First Server Ordered Scene", feed.items[0].title)
        assertEquals("15:15", feed.items[0].duration)
        assertEquals("4K", feed.items[0].qualityLabel)
        assertEquals("https://thumb-p1.xhcdn.com/first.jpg", feed.items[0].coverUrl)
        assertEquals("xh202", feed.items[1].id)
        assertEquals("1:01:05", feed.items[1].duration)
        assertEquals("HD", feed.items[1].qualityLabel)
        assertEquals("https://xhamster.com/videos/second-scene-xh202", feed.items[1].videoUrl)

        val lastPageFeed = XhamsterCatalogScraper.parseProfileFeedFromHtml(
            html = sampleHtml,
            fallbackName = "Eva Elfie",
            canonicalProfileUrl = "https://xhamster.com/pornstars/eva-elfie",
            currentPage = 4
        )
        assertFalse(lastPageFeed.hasNextPage)
    }

    @Test
    fun `preference key normalizes url variants and skeleton blueprint resolves 16 by 9 ratio`() {
        val k1 = XhamsterCatalogScraper.buildProfilePreferenceKey(
            "https://xhamster.com/pornstars/eva-elfie",
            "Eva Elfie"
        )
        val k2 = XhamsterCatalogScraper.buildProfilePreferenceKey(
            "https://www.xhamster.com/pornstars/eva-elfie/newest/2?quality=1080p",
            "Eva Elfie"
        )
        val k3 = XhamsterCatalogScraper.buildProfilePreferenceKey(
            XhamsterCatalogScraper.buildActorProfilePerformerId("https://xhamster.com/pornstars/eva-elfie"),
            "Eva Elfie"
        )
        assertEquals(k1, k2)
        assertEquals(k1, k3)

        val catalogId = XhamsterCatalogScraper.buildCustomCatalogueId(
            modelName = "Eva Elfie",
            profileUrl = "https://xhamster.com/pornstars/eva-elfie"
        )
        assertTrue(catalogId.startsWith(XhamsterCatalogScraper.CUSTOM_CATALOGUE_ID_PREFIX))
        assertFalse(HomeSkeletonBlueprint.resolveIsJavRatio(catalogId))
    }

    @Test
    fun `cloud backup codec round-trips custom xhamster catalogues`() {
        val sampleCatalogues = listOf(
            CustomXhamsterCatalogue(
                id = "XHAMSTER_MODEL:pornstars_eva-elfie",
                modelName = "Eva Elfie",
                profileUrl = "https://xhamster.com/pornstars/eva-elfie",
                avatarUrl = "https://ic-nss.xhcdn.com/a/eva.jpg",
                badgeType = "Pornstar",
                addedAt = 1735689600000L
            ),
            CustomXhamsterCatalogue(
                id = "XHAMSTER_MODEL:channels_brazzers",
                modelName = "Brazzers",
                profileUrl = "https://xhamster.com/channels/brazzers",
                avatarUrl = "https://ic-nss.xhcdn.com/a/brazzers.jpg",
                badgeType = "Channel",
                addedAt = 1735690000000L
            )
        )

        val encoded = CloudBackupCodec.encode(
            links = emptyList(),
            actors = emptyList(),
            studios = emptyList(),
            bookmarkedIds = emptySet(),
            savedCatalogScenes = emptyList(),
            savedChaturbateModels = emptyList(),
            uiPrefs = VaultUiPreferences(customXhamsterCatalogues = sampleCatalogues)
        )
        assertEquals(2, encoded.customXhamsterCataloguesCount)
        assertEquals(2, encoded.totalItemsCount)

        val decoded = CloudBackupCodec.decode(encoded.payload).getOrThrow()
        val restored = decoded.uiPrefs?.customXhamsterCatalogues.orEmpty()
        assertEquals(2, restored.size)
        assertEquals("XHAMSTER_MODEL:pornstars_eva-elfie", restored[0].id)
        assertEquals("Eva Elfie", restored[0].modelName)
        assertEquals("https://xhamster.com/pornstars/eva-elfie", restored[0].profileUrl)
        assertEquals("Pornstar", restored[0].badgeType)
        assertEquals("XHAMSTER_MODEL:channels_brazzers", restored[1].id)
        assertEquals("Channel", restored[1].badgeType)
        assertEquals(2, decoded.totalItemCount)
    }
}
