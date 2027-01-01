package at.linuxio.pylon.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** All icons: thin rounded strokes on a grid of 24, drawn for this app and for noteket. */
object Icons {
    private fun icon(name: String, vararg paths: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (path in paths) {
                addPath(
                    addPathNodes(path),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

    val Back by icon("back", "M15 5l-7 7 7 7")
    val Search by icon("search", "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z", "M16 16l4.5 4.5")
    val Plus by icon("plus", "M12 5v14M5 12h14")
    val Camera by icon("camera", "M4 8h3.5l1.5-2.5h6L16.5 8H20v11H4z", "M8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z")
    val Doc by icon("doc", "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6")
    val Check by icon("check", "M5 12.5l4.5 4.5L19 7.5")
    val Close by icon("close", "M6 6l12 12M18 6L6 18")
    val Trash by icon("trash", "M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13M10 11v5M14 11v5")
    val Share by icon(
        "share",
        "M3.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z",
        "M14.5 6a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z",
        "M14.5 18a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z",
        "M8.2 10.8l6.6-3.6M8.2 13.2l6.6 3.6",
    )
    val Up by icon("up", "M6 15l6-6 6 6")
    val Down by icon("down", "M6 9l6 6 6-6")
    val Next by icon("next", "M9 5l7 7-7 7")
    val Image by icon(
        "image",
        "M5.5 5h13a1.5 1.5 0 0 1 1.5 1.5v11a1.5 1.5 0 0 1 -1.5 1.5h-13a1.5 1.5 0 0 1 -1.5 -1.5v-11a1.5 1.5 0 0 1 1.5 -1.5z",
        "M4 16l4.5-4.5L13 16l2.5-2.5L20 18",
        "M14.3 9a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z",
    )
    val Home by icon(
        "home",
        "M5 4h5a1 1 0 0 1 1 1v7a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-7a1 1 0 0 1 1 -1z",
        "M14 4h5a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z",
        "M5 15h5a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z",
        "M14 11h5a1 1 0 0 1 1 1v7a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-7a1 1 0 0 1 1 -1z",
    )
    val Calendar by icon(
        "calendar",
        "M5.5 5.5h13a1.5 1.5 0 0 1 1.5 1.5v11.5a1.5 1.5 0 0 1 -1.5 1.5h-13a1.5 1.5 0 0 1 -1.5 -1.5v-11.5a1.5 1.5 0 0 1 1.5 -1.5z",
        "M4 10h16M8 3.500v4M16 3.500v4",
    )
    val Folder by icon("folder", "M3.500 6h6l2 2.500h9V19h-17z")
    val Sort by icon("sort", "M4 7h16M4 12h11M4 17h6")
    val Edit by icon("edit", "M5 19l1-4L16.500 4.500l3 3L9 18z")
    val Gear by icon(
        "gear",
        "M18.76 10.20 L21.17 10.43 L21.17 13.57 L18.76 13.80 L18.06 15.51 L19.59 17.37 L17.37 19.59 L15.51 18.06 L13.80 18.76 L13.57 21.17 L10.43 21.17 L10.20 18.76 L8.49 18.06 L6.63 19.59 L4.41 17.37 L5.94 15.51 L5.24 13.80 L2.83 13.57 L2.83 10.43 L5.24 10.20 L5.94 8.49 L4.41 6.63 L6.63 4.41 L8.49 5.94 L10.20 5.24 L10.43 2.83 L13.57 2.83 L13.80 5.24 L15.51 5.94 L17.37 4.41 L19.59 6.63 L18.06 8.49z",
        "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z",
    )
    val Bell by icon("bell", "M6 16.500V11a6 6 0 0 1 12 0v5.500l1.500 1.500h-15zM10 20.500h4")
    val Mail by icon("mail", "M5.5 5.5h13a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-9a2 2 0 0 1 2 -2z", "M4 7.500l8 6 8-6")
    val Note by icon("note", "M5 6h14M5 10.500h14M5 15h6M13 19.500l1-3 5-5 2 2-5 5z")
    val Clock by icon("clock", "M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z", "M12 7.500V12l3 2")
    val Palette by icon(
        "palette",
        "M12 4a8 8 0 1 0 0 16c1.500 0 2-1 1.500-2.200-.600-1.500.300-2.800 2-2.800H18a2.500 2.500 0 0 0 2-2.800C19.500 7.500 16.200 4 12 4z",
        "M8 11h.010M11 8h.010M15 8.500h.010",
    )
    val Backup by icon("backup", "M4 5h16v5H4zM4 14h16v5H4zM7.5 7.5h.01M7.5 16.5h.01M11 7.5h5M11 16.5h5")
    val Lock by icon(
        "lock",
        "M7 10.5h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z",
        "M8 10.500V7.500a4 4 0 0 1 8 0v3",
    )

    // what a Proxmox server is made of
    val Server by icon("server", "M5.5 4h13A1.5 1.5 0 0 1 20 5.5v4a1.5 1.5 0 0 1-1.500 1.500h-13A1.500 1.500 0 0 1 4 9.500v-4A1.500 1.500 0 0 1 5.500 4z", "M5.5 13h13a1.500 1.500 0 0 1 1.500 1.500v4a1.500 1.500 0 0 1-1.500 1.500h-13A1.500 1.500 0 0 1 4 18.500v-4A1.500 1.500 0 0 1 5.500 13z", "M7.500 7.500h.01M7.500 16.500h.01")
    val Monitor by icon("monitor", "M5 5h14a1.500 1.500 0 0 1 1.500 1.500v8A1.500 1.500 0 0 1 19 16H5a1.500 1.500 0 0 1-1.500-1.500v-8A1.500 1.500 0 0 1 5 5z", "M9 20h6M12 16v4")
    val Cube by icon("cube", "M12 3.500l7.500 4.250v8.500L12 20.500l-7.500-4.250v-8.500z", "M4.500 7.750L12 12l7.500-4.250M12 12v8.500")
    val Cpu by icon("cpu", "M7 7h10v10H7z", "M10 4v3M14 4v3M10 17v3M14 17v3M4 10h3M4 14h3M17 10h3M17 14h3")
    val Memory by icon("memory", "M3.500 8h17v8h-17z", "M7 11v2M11 11v2M15 11v2M6 16v2.500M10 16v2.500M14 16v2.500M18 16v2.500")
    val Disk by icon("disk", "M5 6c0-1.400 3.100-2.500 7-2.500s7 1.100 7 2.500-3.100 2.500-7 2.500S5 7.400 5 6z", "M5 6v12c0 1.400 3.100 2.500 7 2.500s7-1.100 7-2.500V6", "M5 12c0 1.400 3.100 2.500 7 2.500s7-1.100 7-2.500")
    val Network by icon("network", "M9.500 4h5v4.500h-5zM4 15.500h5V20H4zM15 15.500h5V20h-5z", "M12 8.500V12M6.500 15.500V12h11v3.500")
    val Power by icon("power", "M12 4v7.500", "M7.800 6.800a7.500 7.500 0 1 0 8.400 0")
    val Play by icon("play", "M8 5.500l10.500 6.500L8 18.500z")
    val Stop by icon("stop", "M7 7h10v10H7z")
    val Pause by icon("pause", "M9 6v12M15 6v12")
    val Restart by icon("restart", "M19 12a7 7 0 1 1-2.050-4.950", "M17.500 3.500v4h-4")
    val Terminal by icon("terminal", "M4.500 5h15A1.500 1.500 0 0 1 21 6.500v11a1.500 1.500 0 0 1-1.500 1.500h-15A1.500 1.500 0 0 1 3 17.500v-11A1.500 1.500 0 0 1 4.500 5z", "M7 9.500l3 2.500-3 2.500M12.500 15H17")
    val Camera2 by icon("snapshot", "M4 8h3.500l1.500-2.500h6L16.500 8H20v11H4z", "M8.500 13a3.500 3.500 0 1 0 7 0a3.500 3.500 0 1 0-7 0z")
    val Move by icon("move", "M4 12h14M13 7l5 5-5 5M21 5v14")
    val Copy by icon("copy", "M9 9h10v11H9z", "M5 15V4h10")
    val Shield by icon("shield", "M12 3.500l7 2.500v5.500c0 4.500-3 7.500-7 9-4-1.500-7-4.500-7-9V6z")
    val Pulse by icon("pulse", "M3 12h4l2.500-6 5 12 2.500-6h4")
    val Users by icon("users", "M6 8a3 3 0 1 0 6 0a3 3 0 1 0-6 0z", "M3.500 19c0-3.300 2.500-5.500 5.500-5.500s5.500 2.200 5.500 5.500", "M15.500 5.500a3 3 0 0 1 0 5.500M17 13.800c2.100.700 3.500 2.600 3.500 5.200")
    val Disc by icon("disc", "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0z", "M10 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0z")
    val Key by icon("key", "M4 15a4.500 4.500 0 1 0 9 0a4.500 4.500 0 1 0-9 0z", "M11.700 11.800L19 4.500M16 7.500l2.500 2.500")
    val List by icon("list", "M9 7h11M9 12h11M9 17h11M4.500 7h.01M4.500 12h.01M4.500 17h.01")
    val More by icon("more", "M6 12h.01M12 12h.01M18 12h.01")
    val Alert by icon("alert", "M12 4.500L21 19.500H3z", "M12 10v4M12 17h.01")
    val Info by icon("info", "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0z", "M12 11v5M12 8h.01")
    val Download by icon("download", "M12 4v11M7 10l5 5 5-5M4 20h16")
    val Upload by icon("upload", "M12 16V5M7 10l5-5 5 5M4 20h16")
    val Layers by icon("layers", "M12 3.500l8 4.250-8 4.250-8-4.250z", "M4 12l8 4.250L20 12", "M4 16.250l8 4.250 8-4.250")
    val Enlarge by icon("enlarge", "M14 4h6v6M20 4l-7 7M10 20H4v-6M4 20l7-7")
    val Keyboard by icon("keyboard", "M4 6.500h16a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z", "M7 10h.01M10.500 10h.01M13.500 10h.01M17 10h.01M8 14h8")
}
