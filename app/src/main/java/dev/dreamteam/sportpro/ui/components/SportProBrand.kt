package dev.dreamteam.sportpro.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.dreamteam.sportpro.R

/** Muestra una parte del PNG original sin alterar ni duplicar el archivo de marca. */
@Composable
private fun BrandImage(
    isDarkTheme: Boolean,
    sourceOffset: IntOffset,
    sourceSize: IntSize,
    width: Dp,
    height: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val resource = if (isDarkTheme) R.drawable.sportpro_logo_dark else R.drawable.sportpro_logo_light
    val bitmap = ImageBitmap.imageResource(resource)
    Image(
        painter = BitmapPainter(bitmap, srcOffset = sourceOffset, srcSize = sourceSize),
        contentDescription = contentDescription,
        modifier = modifier.width(width).height(height),
        contentScale = ContentScale.Fit
    )
}

@Composable
fun SportProBrandMark(isDarkTheme: Boolean, modifier: Modifier = Modifier) {
    BrandImage(
        isDarkTheme = isDarkTheme,
        sourceOffset = IntOffset(140, 100),
        sourceSize = IntSize(1000, 790),
        width = 42.dp,
        height = 42.dp,
        contentDescription = "SportPro",
        modifier = modifier
    )
}

@Composable
fun SportProBrandWordmark(isDarkTheme: Boolean, modifier: Modifier = Modifier) {
    BrandImage(
        isDarkTheme = isDarkTheme,
        sourceOffset = IntOffset(25, 870),
        sourceSize = IntSize(1210, 300),
        width = 150.dp,
        height = 42.dp,
        contentDescription = "SportPro",
        modifier = modifier
    )
}
