package io.github.eduferro26.tempoguard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Nombre y descripción de cada estilo en la página de elegir. */
val Style.label: Int
    get() = if (this == Style.GAUGE) R.string.style_gauge else R.string.style_bands

private val Style.description: Int
    get() = if (this == Style.GAUGE) R.string.style_gauge_desc else R.string.style_bands_desc

// Tarjeta con muestra, variante de karoo-screens (libro de estilo): tarjeta blanca sobre la banda gris,
// muestra de la pantalla a la izquierda del círculo. Se guarda al tocar; no hay botones de confirmar.
private val SampleWidth = 105.6.dp
private val SampleHeight = 141.dp
private val Selected = Color(0xFF0DBA75)

/** Elegir el estilo de la pantalla de datos, viendo una muestra de cada uno. */
@Composable
fun StylePage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        KarooTitleBar(stringResource(R.string.style))
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(KarooColors.Band)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 5.dp, bottom = KarooBackButtonClearance),
        ) {
            Style.entries.forEach { style ->
                StyleCard(style, selected = style == config.style) { onChange(config.copy(style = style)) }
            }
        }
    }
}

@Composable
private fun StyleCard(
    style: Style,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sample =
        remember(style) {
            val width = with(density) { SampleWidth.roundToPx() }
            val height = with(density) { SampleHeight.roundToPx() }
            val state = GuardState.PREVIEW.copy(style = style)
            val bitmap =
                if (style == Style.GAUGE) {
                    GaugePainter(context).render(state, night = false, width, height)
                } else {
                    GuardPainter(context).render(state, night = false, width, height)
                }
            bitmap.asImageBitmap()
        }
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier =
            Modifier
                .padding(start = 9.6.dp, end = 9.6.dp, bottom = 5.dp)
                .fillMaxWidth()
                .height(160.dp)
                .background(KarooColors.Background, shape)
                .border(if (selected) 1.6.dp else 1.07.dp, if (selected) Selected else KarooColors.Accent, shape)
                .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, top = 8.dp).width(80.dp)) {
            Text(stringResource(style.label).uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = KarooColors.Text, maxLines = 1)
            Text(
                stringResource(style.description),
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                color = KarooColors.Text,
            )
        }
        Image(
            bitmap = sample,
            contentDescription = null,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 37.dp)
                    .size(SampleWidth, SampleHeight)
                    .clip(RoundedCornerShape(7.dp))
                    .border(0.5.dp, KarooColors.TextSecondary, RoundedCornerShape(7.dp)),
        )
        Radio(selected, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 10.dp))
    }
}

/** Círculo de la tarjeta: anillo gris sin elegir; relleno verde con una marca blanca al elegir. */
@Composable
private fun Radio(
    selected: Boolean,
    modifier: Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        if (!selected) {
            drawCircle(KarooColors.TextHint, radius = size.minDimension / 2 - 0.5.dp.toPx(), style = Stroke(1.07.dp.toPx()))
            return@Canvas
        }
        drawCircle(Selected)
        // La misma marca que en karoo-screens, en una caja de 38 × 38.
        val unit = size.width / 38f
        val check =
            Path().apply {
                moveTo(10f * unit, 19f * unit)
                lineTo(17f * unit, 26f * unit)
                lineTo(31f * unit, 12f * unit)
            }
        drawPath(check, Color.White, style = Stroke(3.4f * unit))
    }
}
