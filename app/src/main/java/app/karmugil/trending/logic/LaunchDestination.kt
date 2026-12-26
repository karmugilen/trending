package app.karmugil.trending.logic

/**
 * Pure mapping for notification taps, widgets, shortcuts, and legacy Radar
 * deep links after removing the Radar tab.
 *
 * Unit-tested in `LaunchDestinationTest`.
 */
sealed class LaunchDestination {
    /** Open the specific story URL and mark its id read when present. */
    data class OpenStory(val storyId: String?, val url: String) : LaunchDestination()
    /** Open Feed with the "Since last looked" filter active. */
    data object OpenFeedSinceLastLooked : LaunchDestination()
    /** Open Feed normally. */
    data object OpenFeed : LaunchDestination()
}

/**
 * Resolve an incoming launch intent / deep link / notification payload:
 * - A story URL opens the story itself (marking [storyId] read).
 * - Any legacy Radar intent, action, or URI opens Feed with "Since last looked".
 * - Everything else opens Feed.
 */
fun resolveLaunchDestination(
    storyId: String?,
    openUrl: String?,
    openRadar: Boolean = false,
    action: String? = null,
    dataUri: String? = null,
): LaunchDestination {
    val cleanUrl = openUrl?.trim().orEmpty()
    if (cleanUrl.isNotEmpty()) {
        return LaunchDestination.OpenStory(
            storyId = storyId?.trim()?.takeIf { it.isNotEmpty() },
            url = cleanUrl,
        )
    }
    val wantsRadar = openRadar ||
        (action != null && action.contains("radar", ignoreCase = true)) ||
        (dataUri != null && dataUri.contains("radar", ignoreCase = true))
    if (wantsRadar) {
        return LaunchDestination.OpenFeedSinceLastLooked
    }
    return LaunchDestination.OpenFeed
}
