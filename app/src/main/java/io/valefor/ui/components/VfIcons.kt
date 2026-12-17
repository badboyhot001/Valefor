package io.valefor.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import io.valefor.ui.theme.Vf

/**
 * Iconografía propia: trazo fino redondeado, el mismo lenguaje que el sigilo.
 * Se tiñen con Icon(tint = ...). El sigilo es multicolor y se pinta con Image().
 */
object VfIcons {
    private fun icon(name: String, vararg paths: String, width: Float = 1.8f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun filled(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(pathData = addPathNodes(d), fill = SolidColor(Color.White))
        }.build()

    val Bookmark by lazy { icon("bookmark", "M7 3.5h10v17l-5-3.8-5 3.8z") }
    val User by lazy { icon("user", "M12 12.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M4.5 20.5c1.2-3.6 4-5.5 7.5-5.5s6.3 1.9 7.5 5.5") }
    val Star by lazy { icon("star", "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8-5.2-2.8-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z") }
    val StarFilled by lazy { filled("star-filled", "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8-5.2-2.8-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z") }

    val Download by lazy { icon("download", "M12 3.5v11.5", "M7 10l5 5 5-5", "M5 20h14") }
    val Paste by lazy { icon("paste", "M9 3.5h6v3H9z", "M9 5H6.5v15.5h11V5H15", "M9.5 11h5", "M9.5 15h5") }
    val Copy by lazy {
        icon(
            "copy",
            "M9 8.5h10a1.5 1.5 0 0 1 1.5 1.5v10a1.5 1.5 0 0 1-1.5 1.5H9A1.5 1.5 0 0 1 7.5 20V10A1.5 1.5 0 0 1 9 8.5z",
            "M5.5 15.5H5A1.5 1.5 0 0 1 3.5 14V5A1.5 1.5 0 0 1 5 3.5h9A1.5 1.5 0 0 1 15.5 5v.5",
        )
    }
    val Link by lazy {
        icon(
            "link",
            "M10 14a4 4 0 0 0 5.66 0l3-3a4 4 0 1 0-5.66-5.66l-1 1",
            "M14 10a4 4 0 0 0-5.66 0l-3 3a4 4 0 1 0 5.66 5.66l1-1",
        )
    }
    val Close by lazy { icon("close", "M6.5 6.5l11 11", "M17.5 6.5l-11 11") }
    val Search by lazy { icon("search", "M11 4.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "M15.8 15.8L20 20") }
    val Check by lazy { icon("check", "M5 12.5l4.5 4.5L19 7.5", width = 2.6f) }
    val Back by lazy { icon("back", "M15 5l-7 7 7 7") }
    val Logout by lazy { icon("logout", "M14 4H6.5v16H14", "M10 12h10.5", "M17.5 8.5L21 12l-3.5 3.5") }
    val Trash by lazy { icon("trash", "M4.5 7h15", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10 11v5.5", "M14 11v5.5") }
    val Refresh by lazy { icon("refresh", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4.5v4h-4") }
    /** Anillo partido (como el de los estados) con un "play" dentro. */
    val Status by lazy {
        icon(
            "status",
            "M13.5 3.6a8.5 8.5 0 0 1 6.6 5.6",
            "M20.5 12.6a8.5 8.5 0 0 1-3.4 6.2",
            "M14 20.3a8.5 8.5 0 0 1-5.2-.3",
            "M5.6 17.6a8.5 8.5 0 0 1-2.1-6.3",
            "M4.6 7.9a8.5 8.5 0 0 1 5.8-4.3",
            "M10.2 9.2l4.6 2.8-4.6 2.8z",
        )
    }
    val Plus by lazy { icon("plus", "M12 5v14", "M5 12h14") }
    val Stack by lazy { icon("stack", "M8.5 8.5h11v11h-11z", "M4.5 15.5v-11h11") }

    /** Engranaje de ajustes (8 dientes), con el mismo trazo que el resto. */
    val Gear by lazy {
        icon(
            "gear",
            "M18.95,10.14 L21.42,10.17 L21.42,13.83 L18.95,13.86 L18.24,15.60 L19.96,17.37 L17.37,19.96 L15.60,18.24 L13.86,18.95 L13.83,21.42 L10.17,21.42 L10.14,18.95 L8.40,18.24 L6.63,19.96 L4.04,17.37 L5.76,15.60 L5.05,13.86 L2.58,13.83 L2.58,10.17 L5.05,10.14 L5.76,8.40 L4.04,6.63 L6.63,4.04 L8.40,5.76 L10.14,5.05 L10.17,2.58 L13.83,2.58 L13.86,5.05 L15.60,5.76 L17.37,4.04 L19.96,6.63 L18.24,8.40Z",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        )
    }

    /** Estrella de invocación. */
    val Summon by lazy { icon("summon", "M12 3.2l2.3 6.3h6.6l-5.3 4 2 6.5-5.6-3.9-5.6 3.9 2-6.5-5.3-4h6.6z") }

    /** Iconos de las 5 plataformas para la barra inferior (mismo trazo fino redondeado). */
    val Instagram by lazy {
        ImageVector.Builder("instagram", 24.dp, 24.dp, 24f, 24f).apply {
            fun stroke(d: String, w: Float = 1.8f) = addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.White),
                strokeLineWidth = w,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            stroke("M7 3.5h10a3.5 3.5 0 0 1 3.5 3.5v10a3.5 3.5 0 0 1-3.5 3.5H7a3.5 3.5 0 0 1-3.5-3.5V7A3.5 3.5 0 0 1 7 3.5z")
            stroke("M12 8.2a3.8 3.8 0 1 0 0 7.6a3.8 3.8 0 1 0 0-7.6z")
            addPath(pathData = addPathNodes("M16.2 7.2a1 1 0 1 0 2 0a1 1 0 1 0-2 0"), fill = SolidColor(Color.White))
        }.build()
    }

    val Facebook by lazy {
        icon(
            "facebook",
            "M16.2 4h-2.3a4.2 4.2 0 0 0-4.2 4.2V11H7.2v3.2h2.5v6.3h3.4v-6.3h2.7l.6-3.2h-3.3V8.4c0-.9.5-1.4 1.4-1.4h1.7z",
        )
    }

    val XLogo by lazy {
        icon(
            "x-logo",
            "M4.5 4h3.8l11.2 16h-3.8z",
            "M19 4L13.1 10.8",
            "M10.9 13.2L5 20",
        )
    }

    val WhatsApp by lazy {
        icon(
            "whatsapp",
            "M4 20l1.1-4.1A8.2 8.2 0 1 1 8.2 18.7z",
            "M9.2 8.8c-.4.9-.2 2.4 1.3 3.9s3 1.7 3.9 1.3l1.1-.6 1.4 1.2c.2.2.2.6 0 .8-.8.9-2.2 1.2-3.8.5-2.1-.9-4.1-2.9-5-5-.7-1.6-.4-3 .5-3.8.2-.2.6-.2.8 0l1.2 1.4z",
        )
    }

    val Telegram by lazy {
        icon(
            "telegram",
            "M20.5 4.8L3.5 11.5l5.3 1.9 8.7-5.8-6.4 7.1 6.8 5z",
            "M8.8 13.4l1.7 5.6 2.5-2.6",
        )
    }

    val Play by lazy {
        ImageVector.Builder("play", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(pathData = addPathNodes("M8 5.5v13l10.5-6.5z"), fill = SolidColor(Color.White))
        }.build()
    }

    /** Sigilo de Valefor, mismas rutas que assets/brand/sigil.svg y el icono de la app. */
    val Sigil by lazy {
        ImageVector.Builder("sigil", 100.dp, 100.dp, 100f, 100f).apply {
            fun stroke(d: String, color: Color, w: Float) = addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(color),
                strokeLineWidth = w,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            fun dot(cx: Float, cy: Float, r: Float) = addPath(
                pathData = addPathNodes("M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"),
                fill = SolidColor(Vf.Bronze),
            )
            stroke("M8,50 a42,42 0 1,0 84,0 a42,42 0 1,0 -84,0", Vf.Text, 3.5f)
            stroke("M36,31 L43,17 L50,28 L57,17 L64,31", Vf.Jade, 5f)
            stroke("M26,43 H74", Vf.Jade, 5f)
            stroke("M50,28 V72", Vf.Jade, 5f)
            stroke("M37,59 L50,72 L63,59", Vf.Jade, 5f)
            stroke("M36,82 H64", Vf.Text, 5f)
            dot(26f, 43f, 5f); dot(74f, 43f, 5f); dot(43f, 17f, 3.5f); dot(57f, 17f, 3.5f)
        }.build()
    }
}
