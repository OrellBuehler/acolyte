package ch.orellbuehler.acolyte.tv.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import ch.orellbuehler.acolyte.feature.downloads.BarTone
import ch.orellbuehler.acolyte.tv.theme.TvColors

@Composable
@ReadOnlyComposable
fun tvBarColor(tone: BarTone): Color = TvColors.dot(tone.tone)
