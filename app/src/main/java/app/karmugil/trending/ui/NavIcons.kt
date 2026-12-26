package app.karmugil.trending.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Additional Material Symbols icons (Apache 2.0) for bottom navigation,
 * Saved, Radar, Settings, and Onboarding. Kept separate from AppIcons.kt.
 */
object NavIcons {
    val Feed = icon(
        "Feed",
        "M19,3H5C3.9,3 3,3.9 3,5v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V5C21,3.9 20.1,3 19,3zM19,19H5V5h14V19zM7,7h10v2H7V7zM7,11h10v2H7V11zM7,15h7v2H7V15z",
    )
    val Sort = icon(
        "Sort",
        "M3,18h6v-2H3V18zM3,6v2h18V6H3zM3,13h12v-2H3V13z",
    )
    val Backup = icon(
        "Backup",
        "M5,20h14v-2H5V20zM5,10h4v6h6v-6h4l-7,-7 -7,7z",
    )
    val Restore = icon(
        "Restore",
        "M5,20h14v-2H5V20zM19,9h-4V3H9v6H5l7,7 7,-7z",
    )
    val Block = icon(
        "Block",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM4,12c0,-4.42 3.58,-8 8,-8 1.85,0 3.55,0.63 4.9,1.69L5.69,16.9C4.63,15.55 4,13.85 4,12zM12,20c-1.85,0 -3.55,-0.63 -4.9,-1.69L18.31,7.1C19.37,8.45 20,10.15 20,12c0,4.42 -3.58,8 -8,8z",
    )
    val Compact = icon(
        "Compact",
        "M3,5h18v2H3V5zM3,11h18v2H3V11zM3,17h18v2H3V17z",
    )
    val Motion = icon(
        "Motion",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8zM10,15.5l6,-3.5 -6,-3.5V15.5z",
    )
    val Swipe = icon(
        "Swipe",
        "M9.01,14H2v2h7.01v3L13,15l-3.99,-4V14zM14.99,13v-3H22V8h-7.01V5L11,9l3.99,4z",
    )
    val DoneAll = icon(
        "DoneAll",
        "M18,7l-1.41,-1.41 -6.34,6.34 1.41,1.41L18,7zM22.24,5.59L11.66,16.17 7.48,12l-1.41,1.41L11.66,19l12,-12 -1.42,-1.41zM0.41,13.41L6,19l1.41,-1.41L1.83,12 0.41,13.41z",
    )

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
            .build()
}
