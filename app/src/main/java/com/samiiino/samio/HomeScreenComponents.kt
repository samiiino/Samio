package com.samiiino.samio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalTextApi::class)
@Composable
internal fun HomeHeader(
    preferences: LauncherPreferences, timeText: String, dateText: String,
    today: LocalDate, now: LocalTime, isDark: Boolean, fontFamily: FontFamily,
    primaryText: Color, secondaryText: Color, onOpenClock: () -> Unit, onOpenCalendar: () -> Unit
) {
    // Clock styles deliberately use fixed bundled fonts, independent of the user's global font choice.
    val dotMatrixFont = remember {
        FontFamily(
            Font(R.font.doto_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
            Font(R.font.doto_variable, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
            Font(R.font.doto_variable, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
        )
    }
    val interFont = remember {
        FontFamily(
            Font(R.font.inter_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
            Font(R.font.inter_variable, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
            Font(R.font.inter_variable, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
        )
    }
    val geistMonoFont = remember {
        FontFamily(
            Font(R.font.geist_mono_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
            Font(R.font.geist_mono_variable, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
            Font(R.font.geist_mono_variable, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
        )
    }
    val clockModifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable(onClick = onOpenClock)
    val dateModifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable(onClick = onOpenCalendar)

    // Size, weight, colour and alignment are user options that apply to every style.
    val clockSizeSp = (if (preferences.clockSize > 0) preferences.clockSize else CLOCK_SIZE_DEFAULT).sp
    val clockLineSp = clockSizeSp * (HomeDesign.clockLineHeight.value / HomeDesign.clockSize.value)
    val clockWeight = when (preferences.clockWeight) {
        "thin" -> FontWeight.ExtraLight
        "normal" -> FontWeight.Normal
        "medium" -> FontWeight.Medium
        "bold" -> FontWeight.Bold
        else -> FontWeight.Light
    }
    val clockColor = if (preferences.clockAccent) MaterialTheme.colorScheme.primary else primaryText
    val horizontalAlignment = when (preferences.clockAlign) {
        "center" -> Alignment.CenterHorizontally
        "end" -> Alignment.End
        else -> Alignment.Start
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .then(
                if (preferences.clockCard) {
                    Modifier.clip(RoundedCornerShape(LauncherShapeTokens.extraLarge))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.42f))
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                } else Modifier
            ),
        horizontalAlignment = horizontalAlignment
    ) {
    val locale = LocalConfiguration.current.locales[0]
    val day = today.format(DateTimeFormatter.ofPattern("EEEE", locale))
    val shortDate = today.format(DateTimeFormatter.ofPattern("EEEE, d MMM", locale))
    val month = today.format(DateTimeFormatter.ofPattern("MMMM", locale))
    when (preferences.clockStyle) {
        "compact" -> {
            if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, letterSpacing=(-0.6).sp, fontWeight=clockWeight, fontFamily=dotMatrixFont, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) { Spacer(Modifier.height(4.dp)); Text(shortDate, color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier) }
        }
        "date_focus" -> {
            if (preferences.showDate) {
                Text(day.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = interFont, maxLines=1, modifier=dateModifier)
                Text(today.dayOfMonth.toString(), color=clockColor, fontSize=clockSizeSp * 1.25f, lineHeight=clockLineSp * 1.2f, fontWeight=FontWeight.SemiBold, fontFamily = dotMatrixFont, maxLines=1, modifier=dateModifier)
                Text("$month ${today.year}", color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = interFont, maxLines=1, modifier=dateModifier)
            }
            if (preferences.showClock) { Spacer(Modifier.height(4.dp)); Text(timeText, color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = interFont, maxLines=1, modifier=clockModifier) }
        }
        "split" -> Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if (preferences.showClock) Column {
                Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, letterSpacing=(-0.6).sp, fontWeight=clockWeight, fontFamily = dotMatrixFont, maxLines=1, softWrap=false, modifier=clockModifier)
                Text(day.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = interFont, maxLines=1, overflow=TextOverflow.Ellipsis)
            }
            if (preferences.showClock && preferences.showDate) Box(Modifier.width(1.dp).height(42.dp).background(secondaryText.copy(alpha=0.45f)))
            if (preferences.showDate) Column {
                Text(today.dayOfMonth.toString(), color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, fontWeight=clockWeight, fontFamily = dotMatrixFont, maxLines=1, modifier=dateModifier)
                Text(today.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)).uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = interFont, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
            }
        }
        "editorial" -> {
            if (preferences.showDate) {
                Text(day.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, modifier=dateModifier)
                Text(month.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, modifier=dateModifier)
                Text(today.dayOfMonth.toString(), color=clockColor, fontSize=clockSizeSp * 1.35f, lineHeight=clockLineSp * 1.25f, fontWeight=clockWeight, fontFamily = fontFamily, maxLines=1, modifier=dateModifier)
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text(today.year.toString(), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily)
                    if (preferences.showClock) Text(timeText, color=clockColor, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, modifier=clockModifier)
                }
            } else if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, fontWeight=clockWeight, fontFamily = fontFamily, maxLines=1, modifier=clockModifier)
        }
        "digital" -> {
            if (preferences.showDate) Text(shortDate.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
            if (preferences.showClock) { Spacer(Modifier.height(4.dp)); Box(Modifier.fillMaxWidth(HomeDesign.progressTrackWidth).height(1.dp).background(secondaryText.copy(alpha=0.45f))); Spacer(Modifier.height(4.dp)); Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, letterSpacing=(-0.6).sp, fontWeight=clockWeight, fontFamily = geistMonoFont, maxLines=1, softWrap=false, modifier=clockModifier); Spacer(Modifier.height(4.dp)); Box(Modifier.fillMaxWidth(HomeDesign.progressTrackWidth).height(1.dp).background(secondaryText.copy(alpha=0.45f))) }
        }
        "vertical_stack" -> {
            val hourPart = timeText.substringBefore(":").trim()
            val minutePart = timeText.substringAfter(":", "").take(2)
            if (preferences.showClock) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp), modifier = clockModifier) {
                    Text(hourPart, color = clockColor, fontSize = clockSizeSp * 1.15f, lineHeight = clockLineSp * 1.08f, letterSpacing = (-0.6).sp, fontWeight = clockWeight, fontFamily = dotMatrixFont, maxLines = 1, softWrap = false)
                    Text(minutePart, color = clockColor, fontSize = clockSizeSp * 1.15f, lineHeight = clockLineSp * 1.08f, letterSpacing = (-0.6).sp, fontWeight = clockWeight, fontFamily = dotMatrixFont, maxLines = 1, softWrap = false)
                }
            }
            if (preferences.showDate) { Spacer(Modifier.height(1.dp)); Text(shortDate, color = secondaryText, fontSize = HomeDesign.dateSize, lineHeight = HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = dateModifier) }
        }
        "binary_dot_minimal" -> {
            if (preferences.showClock) {
                Text(timeText, color = secondaryText, fontSize = HomeDesign.dateSize * 0.9f, lineHeight = HomeDesign.dateLineHeight * 0.95f, fontFamily = fontFamily, maxLines = 1, softWrap = false, modifier = clockModifier)
                Spacer(Modifier.height(6.dp))
                BinaryDotClock(hour = now.hour, minute = now.minute, activeColor = MaterialTheme.colorScheme.primary, inactiveColor = secondaryText.copy(alpha = 0.24f))
            }
            if (preferences.showDate) {
                Spacer(Modifier.height(5.dp))
                Text(
                    today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)),
                    color = secondaryText,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = dateModifier
                )
            }
        }
        "dual_bar" -> {
            if (preferences.showClock) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DualBarClock(hour = now.hour, minute = now.minute, activeColor = MaterialTheme.colorScheme.primary, inactiveColor = secondaryText.copy(alpha = 0.24f))
                    Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                        Text(timeText, color = secondaryText, fontSize = HomeDesign.dateSize, lineHeight = HomeDesign.dateLineHeight, fontFamily = dotMatrixFont, maxLines = 1, softWrap = false, modifier = clockModifier)
                    }
                }
            }
            if (preferences.showDate) { Spacer(Modifier.height(4.dp)); Text(shortDate, color = secondaryText, fontSize = HomeDesign.dateSize, lineHeight = HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = dateModifier) }
        }
        "text_clock" -> {
            val hourWord = numberWord(if (now.hour % 12 == 0) 12 else now.hour % 12)
            val minuteWord = numberWord(now.minute)
            if (preferences.showClock) {
                Text(hourWord, color=clockColor, fontSize=clockSizeSp * 0.78f, lineHeight=clockLineSp * 0.82f, fontWeight=FontWeight.Medium, fontFamily=dotMatrixFont, maxLines=1, softWrap=false, modifier=clockModifier)
            }
            if (preferences.showDate) {
                Spacer(Modifier.height(1.dp))
                Text(today.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale)), color=secondaryText, fontSize=10.sp, lineHeight=13.sp, fontFamily=fontFamily, maxLines=1, modifier=dateModifier)
            }
            if (preferences.showClock) {
                Spacer(Modifier.height(1.dp))
                Text(minuteWord, color=clockColor, fontSize=clockSizeSp * 0.78f, lineHeight=clockLineSp * 0.82f, fontWeight=FontWeight.Medium, fontFamily=dotMatrixFont, maxLines=1, softWrap=false, modifier=clockModifier)
            }
        }
        "bold_block" -> {
            if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp * 1.1f, lineHeight=clockLineSp * 1.05f, letterSpacing=(-1.2).sp, fontWeight=FontWeight.SemiBold, fontFamily = interFont, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) Text(shortDate.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize * 0.85f, lineHeight=HomeDesign.dateLineHeight, letterSpacing=1.6.sp, fontFamily = interFont, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
        }
        "serif" -> {
            if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, fontWeight=clockWeight, fontFamily = FontFamily.Serif, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) Text(dateText, color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontFamily = FontFamily.Serif, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
        }
        "terminal" -> {
            if (preferences.showClock) Text("> $timeText", color=clockColor, fontSize=clockSizeSp * 0.8f, lineHeight=clockLineSp * 0.85f, fontWeight=clockWeight, fontFamily = geistMonoFont, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) Text("# " + today.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)).lowercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize * 0.85f, lineHeight=HomeDesign.dateLineHeight, fontFamily = geistMonoFont, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
        }
        "analog" -> {
            if (preferences.showClock) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AnalogClock(hour = now.hour, minute = now.minute, size = (clockSizeSp.value * 2f).dp, lineColor = clockColor, accentColor = MaterialTheme.colorScheme.primary, modifier = clockModifier)
                Column {
                    Text(timeText, color = clockColor, fontSize = clockSizeSp * 0.5f, lineHeight = clockLineSp * 0.55f, fontWeight = clockWeight, fontFamily = interFont, maxLines = 1, softWrap = false)
                    if (preferences.showDate) Text(shortDate, color = secondaryText, fontSize = HomeDesign.dateSize, lineHeight = HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = dateModifier)
                }
            } else if (preferences.showDate) Text(shortDate, color = secondaryText, fontSize = HomeDesign.dateSize, lineHeight = HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = dateModifier)
        }
        "stack" -> {
            val parts = timeText.split(':')
            val hours = parts.firstOrNull().orEmpty().trim()
            val rest = parts.getOrNull(1).orEmpty()
            val minutes = rest.take(2)
            val suffix = rest.drop(2).trim()
            val big = (if (preferences.clockSize > 0) preferences.clockSize else 96).sp
            val tight = big * 0.88f
            if (preferences.showClock) {
                Column(modifier = clockModifier, horizontalAlignment = horizontalAlignment) {
                    Text(hours, color = primaryText, fontSize = big, lineHeight = tight, letterSpacing = (-3).sp, fontWeight = FontWeight.Black, fontFamily = interFont, maxLines = 1, softWrap = false)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(minutes, color = MaterialTheme.colorScheme.primary, fontSize = big, lineHeight = tight, letterSpacing = (-3).sp, fontWeight = FontWeight.Black, fontFamily = interFont, maxLines = 1, softWrap = false)
                        if (suffix.isNotEmpty()) {
                            Text(suffix.uppercase(), color = secondaryText, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = interFont, modifier = Modifier.padding(start = 8.dp, bottom = 14.dp))
                        }
                    }
                }
            }
            if (preferences.showDate) {
                Spacer(Modifier.height(10.dp))
                Text(shortDate.uppercase(locale), color = secondaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, fontFamily = interFont, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = dateModifier)
            }
        }
        "week_dots" -> {
            if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, letterSpacing=(-0.6).sp, fontWeight=clockWeight, fontFamily = fontFamily, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) {
                Spacer(Modifier.height(4.dp))
                WeekDots(todayIndex = today.dayOfWeek.value - 1, activeColor = MaterialTheme.colorScheme.primary, inactiveColor = secondaryText.copy(alpha = 0.28f))
                Spacer(Modifier.height(4.dp))
                Text(shortDate, color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
            }
        }
        else -> {
            if (preferences.showDate) Text(day.uppercase(locale), color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier)
            if (preferences.showClock) Text(timeText, color=clockColor, fontSize=clockSizeSp, lineHeight=clockLineSp, letterSpacing=(-0.6).sp, fontWeight=clockWeight, fontFamily = fontFamily, maxLines=1, softWrap=false, modifier=clockModifier)
            if (preferences.showDate) { Spacer(Modifier.height(HomeDesign.clockToDate)); Text(dateText, color=secondaryText, fontSize=HomeDesign.dateSize, lineHeight=HomeDesign.dateLineHeight, fontFamily = fontFamily, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=dateModifier) }
        }
    }
    }
    if (preferences.showYearProgress || preferences.showDayProgress) {
        Spacer(Modifier.height(HomeDesign.progressLineGap))
        if (preferences.showYearProgress) ProgressLine(label="Year in progress", percent=(today.dayOfYear*100f/today.lengthOfYear()).toInt(), primaryText=primaryText, secondaryText=secondaryText, fill=MaterialTheme.colorScheme.primary, track=if(isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest)
        if (preferences.showDayProgress) {
            if (preferences.showYearProgress) Spacer(Modifier.height(HomeDesign.progressLineGap))
            ProgressLine(label="Day in progress", percent=(now.toSecondOfDay()*100f/86400f).toInt(), primaryText=primaryText, secondaryText=secondaryText, fill=MaterialTheme.colorScheme.primary, track=if(isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest)
        }
    }
}

private fun numberWord(value: Int): String {
    val units = listOf("Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen")
    val tens = listOf("", "", "Twenty", "Thirty", "Forty", "Fifty")
    return when {
        value < 0 -> ""
        value < 20 -> units[value]
        value < 60 -> tens[value / 10] + if (value % 10 == 0) "" else " " + units[value % 10]
        else -> value.toString()
    }
}

@Composable
private fun BinaryDotClock(hour: Int, minute: Int, activeColor: Color, inactiveColor: Color) {
    Canvas(modifier = Modifier.width(88.dp).height(24.dp)) {
        val dotRadius = 3.4.dp.toPx()
        val gap = 4.8.dp.toPx()
        val rowGap = 8.dp.toPx()
        val hourBits = hour.coerceIn(0, 23).toString(2).padStart(5, '0')
        val minuteBits = minute.coerceIn(0, 59).toString(2).padStart(6, '0')
        val rows = listOf(hourBits, minuteBits)
        rows.forEachIndexed { rowIndex, bits ->
            val y = dotRadius + rowIndex * (dotRadius * 2 + rowGap)
            val startX = if (rowIndex == 0) 0f else 0f
            bits.forEachIndexed { index, bit ->
                val x = startX + dotRadius + index * (dotRadius * 2 + gap)
                drawRect(color = if (bit == '1') activeColor else inactiveColor, topLeft = Offset(x - dotRadius, y - dotRadius), size = androidx.compose.ui.geometry.Size(dotRadius * 2, dotRadius * 2))
            }
        }
    }
}

@Composable
private fun DualBarClock(hour: Int, minute: Int, activeColor: Color, inactiveColor: Color) {
    Canvas(modifier = Modifier.width(64.dp).height(22.dp)) {
        val barHeight = 6.dp.toPx()
        val rowGap = 5.dp.toPx()
        val values = listOf(
            hour.coerceIn(0, 23) / 23f,
            minute.coerceIn(0, 59) / 59f
        )
        values.forEachIndexed { index, fraction ->
            val top = index * (barHeight + rowGap)
            drawRect(
                color = inactiveColor,
                topLeft = Offset(0f, top),
                size = androidx.compose.ui.geometry.Size(size.width, barHeight)
            )
            drawRect(
                color = activeColor,
                topLeft = Offset(0f, top),
                size = androidx.compose.ui.geometry.Size(size.width * fraction, barHeight)
            )
        }
    }
}

@Composable
internal fun ProgressLine(
    label: String,
    percent: Int,
    primaryText: Color,
    secondaryText: Color,
    fill: Color,
    track: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HomeDesign.progressLabelGap)
    ) {
        Text(
            "$label $percent%",
            color = primaryText,
            fontSize = HomeDesign.progressLabelSize,
            lineHeight = HomeDesign.progressLabelLineHeight,
            fontWeight = FontWeight.Normal
        )
        Canvas(
            modifier = Modifier.fillMaxWidth(HomeDesign.progressTrackWidth).height(HomeDesign.progressTrackHeight)
        ) {
            val centerY = size.height / 2f
            val strokeWidth = size.height
            val progressFraction = percent.coerceIn(0, 100) / 100f
            drawLine(
                color = track.copy(alpha = 0.85f),
                start = Offset(0f, centerY),
                end = Offset(size.width, centerY),
                strokeWidth = strokeWidth,
                cap = androidx.compose.ui.graphics.StrokeCap.Butt
            )
            if (progressFraction > 0f) {
                drawLine(
                    color = fill,
                    start = Offset(0f, centerY),
                    end = Offset(size.width * progressFraction, centerY),
                    strokeWidth = strokeWidth,
                    cap = androidx.compose.ui.graphics.StrokeCap.Butt
                )
            }
        }
    }
}

@Composable
private fun AnalogClock(hour: Int, minute: Int, size: androidx.compose.ui.unit.Dp, lineColor: Color, accentColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.width(size).height(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val stroke = 1.5.dp.toPx()
        drawCircle(color = lineColor.copy(alpha = 0.55f), radius = r - stroke, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
        // Four tick marks keep the face readable without a costly 12-mark dial.
        listOf(0.0, 90.0, 180.0, 270.0).forEach { deg ->
            val rad = Math.toRadians(deg - 90.0)
            val dir = Offset(Math.cos(rad).toFloat(), Math.sin(rad).toFloat())
            drawLine(lineColor.copy(alpha = 0.7f), c + dir * (r * 0.8f), c + dir * (r * 0.93f), strokeWidth = stroke)
        }
        val minuteAngle = Math.toRadians(minute * 6.0 - 90.0)
        val hourAngle = Math.toRadians((hour % 12) * 30.0 + minute * 0.5 - 90.0)
        val hourEnd = c + Offset(Math.cos(hourAngle).toFloat(), Math.sin(hourAngle).toFloat()) * (r * 0.5f)
        val minuteEnd = c + Offset(Math.cos(minuteAngle).toFloat(), Math.sin(minuteAngle).toFloat()) * (r * 0.75f)
        drawLine(lineColor, c, hourEnd, strokeWidth = stroke * 2f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accentColor, c, minuteEnd, strokeWidth = stroke * 1.4f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(color = accentColor, radius = stroke * 1.6f, center = c)
    }
}

@Composable
private fun WeekDots(todayIndex: Int, activeColor: Color, inactiveColor: Color) {
    Canvas(modifier = Modifier.width(88.dp).height(8.dp)) {
        val radius = 3.dp.toPx()
        val gap = (size.width - radius * 2 * 7) / 6f
        for (i in 0 until 7) {
            drawCircle(
                color = if (i == todayIndex) activeColor else inactiveColor,
                radius = if (i == todayIndex) radius * 1.15f else radius,
                center = Offset(radius + i * (radius * 2 + gap), size.height / 2f)
            )
        }
    }
}
