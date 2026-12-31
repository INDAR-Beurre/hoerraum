package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path

public val Icons.Rounded.Speed: ImageVector
    get() {
        if (_speed != null) {
            return _speed!!
        }
        _speed = materialIcon(name = "Rounded.Speed") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 240-degree speedometer dial arc centered at (12, 14), radius 8.5.
                moveTo(4.64f, 18.25f)
                arcTo(
                    horizontalEllipseRadius = 8.5f,
                    verticalEllipseRadius = 8.5f,
                    theta = 0.0f,
                    isMoreThanHalf = true,
                    isPositiveArc = true,
                    x1 = 19.36f,
                    y1 = 18.25f,
                )
                // Needle pointing toward higher speed.
                moveTo(12.0f, 14.5f)
                lineTo(16.2f, 10.3f)
            }
            path(fill = SolidColor(Color.Black)) {
                // Center pivot dot at (12, 14.5), radius 1.65.
                moveTo(12.0f, 12.85f)
                arcToRelative(1.65f, 1.65f, 0.0f, true, true, 0.0f, 3.3f)
                arcToRelative(1.65f, 1.65f, 0.0f, true, true, 0.0f, -3.3f)
                close()
            }
        }
        return _speed!!
    }

private var _speed: ImageVector? = null
