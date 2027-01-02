package app.chuan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Measured before the menu opens, including line wraps and Android font scaling.
internal class StartPageAnchor {
    var rowHeight by mutableIntStateOf(0)
    var groupHeight by mutableIntStateOf(0)
}

@Composable
internal fun StartPageRow(page: Network, dark: Boolean, anchor: StartPageAnchor, open: () -> Unit) {
    val detail = if (dark) Color(0xffb0b1b8) else Color(0xff707177)
    BoxWithConstraints(
        Modifier.fillMaxWidth().onSizeChanged { anchor.rowHeight = it.height }
            .clickable(role = Role.Button, onClick = open)
    ) {
        val stacked = maxWidth < 74.dp + 204.dp * LocalDensity.current.fontScale
        Row(
            Modifier.fillMaxWidth().heightIn(min = 50.dp)
                .padding(start = 15.dp, end = 13.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Glyph(Symbol.HOME, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(SettingsSection.START_PAGE.title, fontSize = 16.sp, lineHeight = 24.sp)
                if (stacked) Text(page.title, color = detail, fontSize = 14.sp, lineHeight = 20.sp)
            }
            if (!stacked) {
                Text(page.title, color = detail, fontSize = 16.sp, lineHeight = 24.sp)
                Spacer(Modifier.width(4.dp))
            }
            CompositionLocalProvider(LocalContentColor provides detail) {
                Glyph(Symbol.CHOICES, Modifier.size(18.dp))
            }
        }
    }
}

/** Open against the trailing edge of the setting. Short windows keep all options reachable by scrolling. */
@Composable
internal fun StartPagePicker(
    platforms: List<Network>, selected: Network, dark: Boolean, compact: Boolean,
    anchor: StartPageAnchor, choose: (Network) -> Unit
) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(155)) }
    val surface = if (dark) Color(0xff303136) else Color.White
    val ink = if (dark) Color(0xfff7f7f8) else Color(0xff141416)
    val accent = if (dark) Color(0xff66adff) else Color(0xff076cea)
    val menuShape = RoundedCornerShape(20.dp)
    BoxWithConstraints(
        Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        val density = LocalDensity.current
        val row = with(density) { maxOf(48.dp, 22.sp.toDp() + 16.dp) }
        val short = maxHeight < row * platforms.size + 10.dp && maxWidth >= 380.dp
        val columns = if (short) 2 else 1
        val rows = platforms.chunked(columns)
        val menuWidth = when {
            short && maxWidth < 506.dp -> maxWidth
            short -> 380.dp
            else -> maxOf(208.dp, 100.dp + 88.dp * density.fontScale)
        }
        val groupTop = if (compact) 54.dp else 79.dp
        val belowGroup = maxWidth - menuWidth < 58.dp + 64.dp * density.fontScale
        val position = with(density) {
            when {
                short -> groupTop
                belowGroup -> groupTop + anchor.groupHeight.toDp() + 4.dp
                else -> groupTop + anchor.rowHeight.toDp() + 4.dp
            }
        }
        val top = minOf(position, (maxHeight - row * rows.size - 10.dp).coerceAtLeast(0.dp))
        Column(
            Modifier.padding(top = top).width(menuWidth)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.85f, 0f)
                    alpha = entrance.value
                    scaleX = .92f + .08f * entrance.value
                    scaleY = scaleX
                    // A nested shadow gets cropped to a rectangle during the alpha animation.
                    shape = menuShape
                    clip = true
                    shadowElevation = 14.dp.toPx() * entrance.value
                }
                .background(surface).border(.5.dp, ink.copy(alpha = .1f), menuShape)
                .verticalScroll(rememberScrollState()).selectableGroup().padding(5.dp)
        ) {
            for (line in rows) {
                Row(Modifier.fillMaxWidth()) {
                    for (site in line) {
                        StartPageOption(site, site == selected, ink, accent, choose, Modifier.weight(1f))
                    }
                    if (line.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StartPageOption(
    site: Network, checked: Boolean, ink: Color, accent: Color, choose: (Network) -> Unit, modifier: Modifier
) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp))
            .selectable(checked, role = Role.RadioButton) { choose(site) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PlatformIcon(site, Modifier.size(22.dp))
        Text(site.title, Modifier.weight(1f), color = ink, fontSize = 16.sp, lineHeight = 22.sp)
        if (checked) CompositionLocalProvider(LocalContentColor provides accent) {
            Glyph(Symbol.CHECK, Modifier.size(20.dp))
        }
    }
}
