package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchDestinationTest {
    @Test
    fun storyUrlOpensStoryAndPreservesId() {
        val dest = resolveLaunchDestination(
            storyId = "hn:42",
            openUrl = "https://example.com/post",
        )
        assertEquals(LaunchDestination.OpenStory("hn:42", "https://example.com/post"), dest)
    }

    @Test
    fun legacyRadarExtraActionOrUriMapsToFeedSinceLastLooked() {
        assertEquals(
            LaunchDestination.OpenFeedSinceLastLooked,
            resolveLaunchDestination(storyId = null, openUrl = null, openRadar = true),
        )
        assertEquals(
            LaunchDestination.OpenFeedSinceLastLooked,
            resolveLaunchDestination(
                storyId = null,
                openUrl = null,
                action = "app.karmugil.trending.OPEN_RADAR",
            ),
        )
        assertEquals(
            LaunchDestination.OpenFeedSinceLastLooked,
            resolveLaunchDestination(
                storyId = null,
                openUrl = null,
                dataUri = "trending://radar/briefing",
            ),
        )
    }

    @Test
    fun plainNotificationOrWidgetLaunchOpensFeed() {
        assertEquals(
            LaunchDestination.OpenFeed,
            resolveLaunchDestination(
                storyId = "hn:42",
                openUrl = null,
                action = "app.karmugil.trending.notification.hn:42:app",
            ),
        )
        assertEquals(
            LaunchDestination.OpenFeed,
            resolveLaunchDestination(storyId = null, openUrl = null),
        )
    }
}
