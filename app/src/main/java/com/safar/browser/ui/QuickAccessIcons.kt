package com.safar.browser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun QuickAccessTileIcon(
    iconKey: String,
    title: String,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(48.dp)
    ) {
        when (iconKey) {
            "google" -> GoogleLogoIcon()
            "wikipedia" -> WikipediaLogoIcon()
            "amazon" -> AmazonLogoIcon()
            "facebook" -> FacebookLogoIcon()
            "x" -> XLogoIcon()
            "weather" -> AccuWeatherLogoIcon()
            else -> CustomSiteIcon(title = title)
        }
    }
}

@Composable
private fun GoogleLogoIcon() {
    Canvas(modifier = Modifier.size(38.dp)) {
        val strokeWidth = size.minDimension * 0.20f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        // Blue bottom-right & crossbar
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green bottom
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow left
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 65f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Red top
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 205f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue horizontal bar
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width * 0.96f, size.height * 0.50f),
            strokeWidth = strokeWidth * 0.92f,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
private fun WikipediaLogoIcon() {
    Text(
        text = "W",
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 31.sp,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun AmazonLogoIcon() {
    val textColor = MaterialTheme.colorScheme.onBackground
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp)
    ) {
        Text(
            text = "a",
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 33.sp,
            color = textColor,
            modifier = Modifier.offset(y = (-5).dp)
        )
        Canvas(
            modifier = Modifier
                .size(40.dp)
                .align(Alignment.BottomCenter)
        ) {
            val smilePath = Path().apply {
                moveTo(size.width * 0.12f, size.height * 0.70f)
                quadraticTo(
                    size.width * 0.48f,
                    size.height * 0.94f,
                    size.width * 0.86f,
                    size.height * 0.68f
                )
            }
            drawPath(
                path = smilePath,
                color = Color(0xFFFF9900),
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
            )
            val arrowPath = Path().apply {
                moveTo(size.width * 0.77f, size.height * 0.64f)
                lineTo(size.width * 0.90f, size.height * 0.67f)
                lineTo(size.width * 0.83f, size.height * 0.80f)
            }
            drawPath(
                path = arrowPath,
                color = Color(0xFFFF9900),
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
private fun FacebookLogoIcon() {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1877F2))
    ) {
        Text(
            text = "f",
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 40.sp,
            color = Color.White,
            lineHeight = 40.sp,
            modifier = Modifier.offset(x = 2.dp, y = 4.dp)
        )
    }
}

@Composable
private fun XLogoIcon() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black)
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            // Left-to-right double-outline band
            val band = Path().apply {
                moveTo(w * 0.08f, h * 0.08f)
                lineTo(w * 0.32f, h * 0.08f)
                lineTo(w * 0.92f, h * 0.92f)
                lineTo(w * 0.68f, h * 0.92f)
                close()
            }
            drawPath(
                path = band,
                color = Color.White,
                style = Stroke(width = 1.9.dp.toPx(), join = StrokeJoin.Round)
            )
            // Right-to-left diagonal stroke
            drawLine(
                color = Color.White,
                start = Offset(w * 0.88f, h * 0.08f),
                end = Offset(w * 0.12f, h * 0.92f),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun AccuWeatherLogoIcon() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.size(48.dp)
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val innerR = size.minDimension * 0.30f
            val outerR = size.minDimension * 0.48f
            val rayCount = 12
            val orange = Color(0xFFF05514)

            for (i in 0 until rayCount) {
                val angle = (i * 2.0 * PI / rayCount)
                val halfSpread = PI / rayCount * 0.55
                val tipX = cx + (outerR * cos(angle)).toFloat()
                val tipY = cy + (outerR * sin(angle)).toFloat()
                val leftX = cx + (innerR * 1.12f * cos(angle - halfSpread)).toFloat()
                val leftY = cy + (innerR * 1.12f * sin(angle - halfSpread)).toFloat()
                val rightX = cx + (innerR * 1.12f * cos(angle + halfSpread)).toFloat()
                val rightY = cy + (innerR * 1.12f * sin(angle + halfSpread)).toFloat()
                val ray = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(leftX, leftY)
                    lineTo(rightX, rightY)
                    close()
                }
                drawPath(ray, color = orange)
            }
            drawCircle(
                color = Color.White,
                radius = innerR * 1.10f,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = orange,
                radius = innerR * 0.94f,
                center = Offset(cx, cy)
            )
        }
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = "AccuWeather",
            color = Color(0xFFF05514),
            fontSize = 6.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun CustomSiteIcon(title: String) {
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        Text(
            text = letter,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun BookmarksStarIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val starPath = Path().apply {
            val cx = w * 0.44f
            val cy = h * 0.50f
            val outer = w * 0.39f
            val inner = w * 0.17f
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) outer else inner
                val angle = -PI / 2.0 + i * PI / 5.0
                val x = cx + (r * cos(angle)).toFloat()
                val y = cy + (r * sin(angle)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(
            path = starPath,
            color = tint,
            style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round)
        )
        // Small list lines on the side matching the screenshot icon
        for (i in 0..2) {
            val y = h * (0.40f + i * 0.14f)
            drawLine(
                color = tint,
                start = Offset(w * 0.72f, y),
                end = Offset(w * 0.94f, y),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun TabsCountIcon(
    count: Int,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(22.dp)
    ) {
        // Back stacked corner
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val backPath = Path().apply {
                moveTo(w * 0.24f, h * 0.12f)
                lineTo(w * 0.80f, h * 0.12f)
                quadraticTo(w * 0.92f, h * 0.12f, w * 0.92f, h * 0.24f)
                lineTo(w * 0.92f, h * 0.76f)
            }
            drawPath(
                path = backPath,
                color = tint,
                style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        // Front rounded square with count number
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.7.dp, tint),
            modifier = Modifier
                .size(16.dp)
                .align(Alignment.BottomStart)
                .padding(0.5.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (count > 99) "99+" else "$count",
                    color = tint,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
