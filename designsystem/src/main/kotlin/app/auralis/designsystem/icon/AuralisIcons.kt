/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Original icon set: 24 dp grid, one stroke width, round ends. */
object AuralisIcons {
    private const val STROKE = 1.7f
    private const val DOT = "a.01.01 0 1 0 .02 0 .01.01 0 1 0-.02 0"

    private fun circle(x: Double, y: Double, r: Double) =
        "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun icon(name: String, vararg strokes: String, fill: String? = null, mirrored: Boolean = false): Lazy<ImageVector> = lazy {
        ImageVector.Builder("Auralis.$name", 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).apply {
            strokes.forEach { data ->
                addPath(
                    pathData = addPathNodes(data),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = STROKE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
            fill?.let { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()
    }

    private const val SPEAKER = "M3.8 9.6v4.8h3.4l4.6 3.9V5.7L7.2 9.6z"

    // Sections
    val Home by icon("Home", "M4 11.6 12 4.8l8 6.8", "M6.2 10v9h11.6v-9")
    val Noise by icon(
        "Noise", "M8.7 8.7a4.7 4.7 0 0 0 0 6.6", "M15.3 8.7a4.7 4.7 0 0 1 0 6.6",
        "M5.6 5.6a9 9 0 0 0 0 12.8", "M18.4 5.6a9 9 0 0 1 0 12.8", fill = circle(12.0, 12.0, 1.6),
    )
    val Controls by icon(
        "Controls", "M7.6 12.3v6a1.9 1.9 0 0 0 3.8 0v-4.6h1.7a4.95 4.95 0 0 0 0-9.9h-1a4.5 4.5 0 0 0-4.5 4.5z",
        "M18.6 15.2v.1", "M18.6 18.6v.1",
    )
    val Audio by icon("Audio", "M6 4.2v6.2M6 15.6v4.2", "M12 4.2v1.4M12 10.8v9", "M18 4.2v8M18 17.4v2.4", circle(6.0, 13.0, 2.4), circle(12.0, 8.2, 2.4), circle(18.0, 14.8, 2.4))
    val Case by icon("Case", "M4.2 10.6A5.8 5.8 0 0 1 10 4.8h4a5.8 5.8 0 0 1 5.8 5.8v2.8a5.8 5.8 0 0 1-5.8 5.8h-4a5.8 5.8 0 0 1-5.8-5.8z", "M4.2 10.6h15.6")
    val Pulse by icon("Pulse", "M3 12.4h3.8L9.4 6l4.8 12 2.5-5.6H21")

    // Navigation and actions
    val Forward by icon("Forward", "M9.5 5.5 16 12l-6.5 6.5", mirrored = true)
    val Back by icon("Back", "M19.5 12H5", "M11 5.6 4.6 12l6.4 6.4", mirrored = true)
    val Check by icon("Check", "M5 12.6 9.8 17.4 19.2 7")
    val Close by icon("Close", "M6.2 6.2 17.8 17.8M17.8 6.2 6.2 17.8")
    val Edit by icon("Edit", "M4.6 19.4l.8-3.8L15.9 5.1a1.9 1.9 0 0 1 2.7 0l.3.3a1.9 1.9 0 0 1 0 2.7L8.4 18.6z", "M13.9 7.1l3 3")
    val Share by icon("Share", "M12 14.8V4.4M8.2 8 12 4.2 15.8 8", "M5.4 12.8v5a1.6 1.6 0 0 0 1.6 1.6h10a1.6 1.6 0 0 0 1.6-1.6v-5")
    val Copy by icon("Copy", "M10.4 8.6h7.4a1.6 1.6 0 0 1 1.6 1.6v7.6a1.6 1.6 0 0 1-1.6 1.6h-7.4a1.6 1.6 0 0 1-1.6-1.6v-7.6a1.6 1.6 0 0 1 1.6-1.6z", "M5.6 15.4a1 1 0 0 1-1-1V6.2a1.6 1.6 0 0 1 1.6-1.6h8.2a1 1 0 0 1 1 1")
    val Delete by icon("Delete", "M4.8 7h14.4M9.8 4.4h4.4", "M6.8 7l.8 11a1.6 1.6 0 0 0 1.6 1.5h5.6a1.6 1.6 0 0 0 1.6-1.5l.8-11", "M10.4 11v4.6M13.6 11v4.6")
    val Refresh by icon("Refresh", "M19.4 12a7.4 7.4 0 1 1-2.2-5.2l2.2 2.2", "M19.4 4.4V9h-4.6")
    val Bluetooth by icon("Bluetooth", "M7 7.6l9.8 8.8L12 20.8V3.2l4.8 4.4L7 16.4")

    // Status
    val Bolt by icon("Bolt", fill = "M13.4 2.8 5.8 13.4h4.8l-.9 7.8 7.7-10.8h-4.9z")
    val Warning by icon("Warning", "M12 4.4 20.6 19H3.4z", "M12 10.2v3.8", "M12 16.6$DOT")
    val Info by icon("Info", circle(12.0, 12.0, 8.2), "M12 11.4v4.8", "M12 8$DOT")
    val Clock by icon("Clock", circle(12.0, 12.0, 8.2), "M12 7.6V12l2.9 2")

    // Features
    val Ear by icon("Ear", "M6.8 10a5.2 5.2 0 0 1 10.4 0c0 3-2.6 3.8-3.1 6.1-.4 1.9-1.4 3.1-3 3.1a3 3 0 0 1-3-3", "M9.7 10.1a2.3 2.3 0 0 1 4.6 0c0 1.5-1.5 1.7-1.7 3.2")
    val Talk by icon("Talk", "M5.2 5.2h13.6a1.7 1.7 0 0 1 1.7 1.7v7.8a1.7 1.7 0 0 1-1.7 1.7h-6.6L7.8 20v-3.6H5.2a1.7 1.7 0 0 1-1.7-1.7V6.9a1.7 1.7 0 0 1 1.7-1.7z", "M8.4 10.8$DOT", "M12 10.8$DOT", "M15.6 10.8$DOT")
    val Person by icon("Person", circle(12.0, 8.4, 3.6), "M5 19.4a7 7 0 0 1 14 0")
    val Mic by icon("Mic", "M9 6.6a3 3 0 0 1 6 0v4.8a3 3 0 0 1-6 0z", "M5.6 11.4a6.4 6.4 0 0 0 12.8 0M12 17.8v2.8")
    val Phone by icon("Phone", "M6.6 4.2h2.8l1.5 3.9-1.9 1.5a11 11 0 0 0 5.4 5.4l1.5-1.9 3.9 1.5v2.8a1.9 1.9 0 0 1-2 1.9A15.4 15.4 0 0 1 4.7 6.2a1.9 1.9 0 0 1 1.9-2z")
    val Moon by icon("Moon", "M19.2 14.4A7.6 7.6 0 0 1 9.6 4.8a7.6 7.6 0 1 0 9.6 9.6z")
    val Tone by icon("Tone", SPEAKER, "M15.2 9.2a4 4 0 0 1 0 5.6", "M17.9 6.6a7.7 7.7 0 0 1 0 10.8")
    val Nod by icon("Nod", circle(12.0, 12.0, 4.2), "M9.4 4.9 12 2.7l2.6 2.2", "M9.4 19.1l2.6 2.2 2.6-2.2")
    val Shake by icon("Shake", circle(12.0, 12.0, 4.2), "M4.9 9.4 2.7 12l2.2 2.6", "M19.1 9.4l2.2 2.6-2.2 2.6")
    val Assistant by icon("Assistant", circle(12.0, 12.0, 8.2), "M8.8 10.8v2.4M12 8.8v6.4M15.2 10.8v2.4")
    val Loop by icon("Loop", "M4.6 11.4V10a3.4 3.4 0 0 1 3.4-3.4h10.6M15.8 3.6l3 3-3 3", "M19.4 12.6V14a3.4 3.4 0 0 1-3.4 3.4H5.4M8.2 20.4l-3-3 3-3")
    val Theme by icon("Theme", circle(12.0, 12.0, 8.0), fill = "M12 4a8 8 0 0 1 0 16z")
    val Shield by icon("Shield", "M12 3.6l7 2.5v5.3c0 4.4-2.9 7.3-7 9-4.1-1.7-7-4.6-7-9V6.1z")
    val Link by icon("Link", "M10.2 13.8l3.6-3.6", "M8.8 11.4l-2.6 2.6a3 3 0 0 0 4.2 4.2l2.4-2.4", "M15.2 12.6l2.6-2.6a3 3 0 0 0-4.2-4.2l-2.4 2.4")
    val List by icon("List", "M5 6.8h14M5 12h14M5 17.2h8.6")

    // Press actions
    val PlayPause by icon("PlayPause", "M4.6 6v12l8.4-6z", "M16.4 6.4v11.2M19.8 6.4v11.2")
    val Next by icon("Next", "M5.4 6v12l9-6z", "M18.4 6.4v11.2")
    val Previous by icon("Previous", "M18.6 6v12l-9-6z", "M5.6 6.4v11.2")
    val VolumeUp by icon("VolumeUp", SPEAKER, "M15.4 12h5.2M18 9.4v5.2")
    val VolumeDown by icon("VolumeDown", SPEAKER, "M15.4 12h5.2")
    val Nothing by icon("Nothing", circle(12.0, 12.0, 8.0), "M6.5 6.5l11 11")
}
