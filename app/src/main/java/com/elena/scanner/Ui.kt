package com.elena.scanner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Colours: one grey ramp, one accent, and warm/hot only where they mean something. */
object C {
    val Deep = Color(0xFF0F0F10)
    val Bg = Color(0xFF141415)
    val Card = Color(0xFF19191B)
    val Raised = Color(0xFF2B2B2E)
    val Line = Color(0x14EDEDED)
    val Text = Color(0xFFEDEDED)
    val Text2 = Color(0xFFA1A1A6)
    val Muted = Color(0xFF85858B)
    val Accent = Color(0xFF4FD1C5)
    val OnAccent = Color(0xFF05201D)
    val Warm = Color(0xFFF0A04B)
    val Hot = Color(0xFFF0676B)
}

val Plex = FontFamily(
    Font(R.font.plex_sans_regular, FontWeight.Normal),
    Font(R.font.plex_sans_medium, FontWeight.Medium)
)
val PlexMono = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Medium)
)

object S {
    val Title = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 32.sp, color = C.Text)
    val Head = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, color = C.Text)
    val Body = TextStyle(fontFamily = Plex, fontSize = 13.sp, lineHeight = 20.sp, color = C.Text2)
    val Button = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
    val Tab = TextStyle(fontFamily = Plex, fontSize = 12.sp, lineHeight = 16.sp)
    val Meta = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, lineHeight = 20.sp, color = C.Muted)
    val Value = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, lineHeight = 20.sp, color = C.Text)
    val Axis = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, lineHeight = 16.sp, color = C.Muted)
    val Figure = TextStyle(fontFamily = PlexMono, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 28.sp, color = C.Text)
    val Big = TextStyle(fontFamily = PlexMono, fontSize = 56.sp, lineHeight = 56.sp, letterSpacing = (-0.02).em, color = C.Text)
}

fun Modifier.hairline() = drawBehind {
    val y = size.height
    drawLine(C.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
}

@Composable
fun ScreenHeader(title: String, meta: String = "") {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
        Text(title, style = S.Title, modifier = Modifier.weight(1f).alignByBaseline())
        if (meta.isNotEmpty()) Text(meta, style = S.Meta, modifier = Modifier.alignByBaseline())
    }
}

@Composable
fun SectionHeader(title: String, meta: String = "") {
    Row(
        Modifier.fillMaxWidth().padding(top = 24.dp).hairline().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = S.Head, modifier = Modifier.weight(1f))
        if (meta.isNotEmpty()) Text(meta, style = S.Meta)
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().background(C.Card, shape).border(1.dp, C.Line, shape).padding(20.dp),
        content = content
    )
}

/** Big reading: a number, its unit, and an optional state on the right. */
@Composable
fun Reading(label: String, value: String, unit: String = "", state: String = "", stateColor: Color = C.Text2) {
    Text(label, style = S.Body)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) {
        Text(
            buildAnnotatedString {
                append(value)
                if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = 20.sp, color = C.Text2, letterSpacing = 0.em)) { append(" $unit") }
            },
            style = S.Big, modifier = Modifier.weight(1f).alignByBaseline()
        )
        if (state.isNotEmpty()) Text(state, style = S.Head, color = stateColor, modifier = Modifier.alignByBaseline())
    }
}

/** The ruler used for every measured value in the app. */
@Composable
fun Ruler(fraction: Float, ticks: Int = 41, height: Dp = 14.dp, tickColor: (Float) -> Color = { C.Text.copy(alpha = 0.75f) }) {
    val f = fraction.coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val stroke = 1.5.dp.toPx()
        val span = size.width - stroke
        for (i in 0 until ticks) {
            val p = i / (ticks - 1f)
            val x = stroke / 2 + span * p
            val top = if (i % 10 == 0) 0f else size.height * 0.36f
            val on = f > 0f && p <= f
            drawLine(if (on) tickColor(p) else C.Text.copy(alpha = 0.16f), Offset(x, top), Offset(x, size.height), stroke)
        }
    }
}

const val WARM_C = 38f
const val HOT_C = 43f

fun tempColor(c: Float) = if (c >= HOT_C) C.Hot else if (c >= WARM_C) C.Warm else C.Accent

/** Battery temperature on a 20 to 50 degree ruler, one tick per degree. */
@Composable
fun TemperatureReading(tempC: Float) {
    val state = if (tempC >= HOT_C) "Hot" else if (tempC >= WARM_C) "Warm" else "Normal"
    Reading("Battery temperature", "%.1f".format(tempC), "°C", state, tempColor(tempC))
    Ruler((tempC - 20f) / 30f, ticks = 31) { p -> tempColor(20f + 30f * p + 0.01f) }
    Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        listOf("20", "30", "40", "50").forEachIndexed { i, t ->
            Text(t, style = S.Axis, modifier = Modifier.align(androidx.compose.ui.BiasAlignment(-1f + i * 2f / 3f, 0f)))
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = C.Text, contentColor = Color(0xFF171717),
            disabledContainerColor = C.Raised, disabledContentColor = C.Text2
        )
    ) { Text(text, style = S.Button) }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, small: Boolean = false) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = if (small) 36.dp else 48.dp),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, C.Line),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF232325), contentColor = C.Text,
            disabledContainerColor = C.Card, disabledContentColor = C.Muted
        )
    ) { Text(text, style = S.Button, fontSize = if (small) 14.sp else 15.sp) }
}

@Composable
fun BootSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, enabled = enabled, onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = C.Accent, checkedThumbColor = C.OnAccent,
            uncheckedTrackColor = Color(0xFF232325), uncheckedThumbColor = C.Text2, uncheckedBorderColor = C.Muted
        )
    )
}

@Composable
fun Progress(fraction: Float? = null) {
    val m = Modifier.fillMaxWidth().padding(top = 12.dp)
    if (fraction == null) LinearProgressIndicator(m, color = C.Accent, trackColor = C.Raised)
    else LinearProgressIndicator(progress = { fraction }, modifier = m, color = C.Accent, trackColor = C.Raised)
}

/** Label on the left, value in the right column. */
@Composable
fun ValueRow(label: String, value: String, valueColor: Color = C.Text) {
    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 12.dp)) {
        Text(label, style = S.Body, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(value, style = S.Value, color = valueColor)
    }
}

/** Title and detail, with an optional control on the right. */
@Composable
fun ActionRow(title: String, detail: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = S.Head)
            if (detail.isNotEmpty()) Text(detail, style = S.Body)
        }
        trailing()
    }
}

/** Splits "11.20 GB" into number and unit for the big readings. */
fun splitBytes(b: Long): Pair<String, String> = fmtBytes(b).let { it.substringBefore(' ') to it.substringAfter(' ') }

/** A single sentence shown as a caption loses its final period, longer text keeps it. */
fun caption(s: String): String = if (s.dropLast(1).contains(". ")) s else s.removeSuffix(".")
