package com.drivecinema.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The TV redesign's own icons (Milestone M3): 2 px round strokes on a 24 px grid, plus its filled star and play. */
object TvLineIcons {
    val Library by line("Library", rect(7f, 3f, 14f, 14f, 2f) + "M12.3 7.2v5.6l4.4-2.8zM3 7v12a2 2 0 0 0 2 2h12")
    val Storage by line("Storage", rect(3f, 4f, 18f, 6.5f, 1.6f) + rect(3f, 13.5f, 18f, 6.5f, 1.6f) + "M7 7.2h.01M7 16.7h.01")
    val FastForward by line("FastForward", "M4 6v12l8-6zM12.5 6v12l8-6z")
    val Help by line("Help", circle(12f, 12f, 9f) + "M9.3 9.4a2.8 2.8 0 1 1 3.9 2.6c-.8.4-1.2.9-1.2 1.8M12 17h.01")
    val Info by line("Info", circle(12f, 12f, 9f) + "M12 11v5.5M12 7.5h.01")
    val Person by line("Person", circle(12f, 8f, 3.8f) + "M4.5 20c.8-4 3.8-6 7.5-6s6.7 2 7.5 6")
    val Refresh by line("Refresh", "M20 12a8 8 0 1 1-2.4-5.7L20 8.5M20 3.5v5h-5")
    val Swap by line("Swap", "M4 8.5h15M15.5 5l3.5 3.5L15.5 12M20 15.5H5M8.5 12L5 15.5 8.5 19")
    val Copy by line("Copy", rect(8f, 8f, 12f, 12f, 2f) + "M4 15V6a2 2 0 0 1 2-2h9")
    val Article by line("Article", rect(4f, 3.5f, 16f, 17f, 2f) + "M8 8h8M8 12h8M8 16h5")
    val Preview by line("Preview", rect(3f, 5f, 18f, 14f, 2f) + "M10 9.2v5.6l4.6-2.8z")
    val Sync by line("Sync", "M4 12a8 8 0 0 1 13.7-5.6L20 8.5M20 12a8 8 0 0 1-13.7 5.6L4 15.5M20 4v4.5h-4.5M4 20v-4.5h4.5")
    val Logout by line("Logout", "M10 4H5v16h5M14.5 8l4 4-4 4M18 12H9.5")
    val Folder by line("Folder", "M3 7a2 2 0 0 1 2-2h4l2.5 3H19a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Desktop by line("Desktop", rect(3f, 4f, 18f, 12f, 2f) + "M9 20h6M12 16v4")
    val Phone by line("Phone", rect(7f, 3f, 10f, 18f, 2f) + "M11 17.5h2")
    val Search by line("Search", circle(10.5f, 10.5f, 6f) + "M15.2 15.2L20.5 20.5")
    val File by line("File", "M6 3h8l5 5v13H6zM14 3v5h5")
    val CheckCircle by line("CheckCircle", circle(12f, 12f, 9f) + "M8 12.3l2.8 2.8L16.2 9.5")
    val Muted by line("Muted", "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5")
    val ChevronRight by line("ChevronRight", "M9.5 6l6 6-6 6")
    val Stack by line("Stack", "M8 4h10a2 2 0 0 1 2 2v11" + rect(4f, 7.5f, 12.5f, 13f, 2f))
    val ChevronDown by line("ChevronDown", "M6 9.5l6 6 6-6")

    val Star by filled("Star", "M12 2.6l2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.5l-5.9 3.1 1.2-6.5L2.5 9.5l6.6-.9z")
    val Play by filled("Play", "M7 4.5v15l12.5-7.5z")
}

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String {
    val (iw, ih) = w - 2 * r to h - 2 * r
    return "M${x + r} ${y}h${iw}a$r $r 0 0 1 $r ${r}v${ih}a$r $r 0 0 1 ${-r} ${r}h${-iw}a$r $r 0 0 1 ${-r} ${-r}v${-ih}a$r $r 0 0 1 $r ${-r}z"
}

private fun line(name: String, pathData: String): Lazy<ImageVector> = lazy {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            addPathNodes(pathData), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
        .build()
}

private fun filled(name: String, pathData: String): Lazy<ImageVector> = lazy {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(pathData), fill = SolidColor(Color.Black)).build()
}
