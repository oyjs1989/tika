package com.tika.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object TikaIcons {
    /** 暂停（两竖条）：明确「暂停但可继续」的语义，替代误读为退出的返回箭头。 */
    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "TikaPause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(7f, 5f)
                curveTo(6.45f, 5f, 6f, 5.45f, 6f, 6f)
                verticalLineTo(18f)
                curveTo(6f, 18.55f, 6.45f, 19f, 7f, 19f)
                horizontalLineTo(9f)
                curveTo(9.55f, 19f, 10f, 18.55f, 10f, 18f)
                verticalLineTo(6f)
                curveTo(10f, 5.45f, 9.55f, 5f, 9f, 5f)
                horizontalLineTo(7f)
                close()
                moveTo(15f, 5f)
                curveTo(14.45f, 5f, 14f, 5.45f, 14f, 6f)
                verticalLineTo(18f)
                curveTo(14f, 18.55f, 14.45f, 19f, 15f, 19f)
                horizontalLineTo(17f)
                curveTo(17.55f, 19f, 18f, 18.55f, 18f, 18f)
                verticalLineTo(6f)
                curveTo(18f, 5.45f, 17.55f, 5f, 17f, 5f)
                horizontalLineTo(15f)
                close()
            }
        }.build()
    }

    val Chat: ImageVector by lazy {
        ImageVector.Builder(
            name = "TikaChat",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 2f)
                horizontalLineTo(4f)
                curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f)
                verticalLineTo(22f)
                lineTo(6f, 18f)
                horizontalLineTo(20f)
                curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f)
                verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f)
                close()
                moveTo(20f, 16f)
                horizontalLineTo(5.17f)
                lineTo(4f, 17.17f)
                verticalLineTo(4f)
                horizontalLineTo(20f)
                verticalLineTo(16f)
                close()
            }
        }.build()
    }
}
