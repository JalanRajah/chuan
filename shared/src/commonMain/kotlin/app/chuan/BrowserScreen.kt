package app.chuan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val day = lightColorScheme(
    primary = Color(0xFF205BF1),
    onPrimary = Color.White,
    background = Color.White,
    surface = Color.White,
    onSurface = Color(0xFF141820),
    surfaceContainer = Color(0xFFF5F6F9),
    onSurfaceVariant = Color(0xFF535E6D),
    outlineVariant = Color(0xFFE3E7ED),
    error = Color(0xFFBA2832)
)

private val night = darkColorScheme(
    primary = Color(0xFF8DB4FF),
    onPrimary = Color(0xFF09295B),
    background = Color(0xFF111318),
    surface = Color(0xFF181B21),
    surfaceContainer = Color(0xFF262A33),
    onSurface = Color(0xFFF4F6FA),
    onSurfaceVariant = Color(0xFFBDC6D4),
    outlineVariant = Color(0xFF353A44)
)

private val glassBarBottom = 20.dp
private val loginShade = Color(0x40000000)
// Also passed to the reader stylesheet so the last item can scroll clear of the floating bar.
val readerClearance = glassBarBottom + GlassBarHeight + 12.dp

@Composable
fun BrowserScreen(controller: BrowserController, webView: @Composable (Modifier) -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) night else day) {
        // The site shades its own viewport. Tint the exposed insets and dock behind
        // the WebView so the card, the page and the keyboard never get a second mask.
        val background = MaterialTheme.colorScheme.background
        val backdrop = if (controller.page.loginVisible) loginShade.compositeOver(background) else background
        val blocked = if (controller.panel is Panel.Settings || controller.panel is Panel.Actions) {
            Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
        } else Modifier
        val accountMotion = rememberAccountSelectMotion((controller.panel as? Panel.Actions)?.picker != null, raiseTitle = true)
        val accountBackdrop = rememberAccountBackdrop(controller.panel)
        Surface(color = backdrop, modifier = Modifier.fillMaxSize().then(blocked)) {
            Box(Modifier.fillMaxSize().imePadding()) {
                // Forms and fixed detail controls end above the dock. A scrolling feed only
                // needs trailing space in the document, so cards still pass behind the glass.
                val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                val edgeToEdge = controller.edgeToEdge
                val pageInsets = if (edgeToEdge) barInsets.only(WindowInsetsSides.Horizontal) else barInsets
                val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val reserveDock = !keyboard && controller.readingOnly && controller.dockPlatforms.isNotEmpty() &&
                    (controller.layout == PageLayout.SAFE || controller.layout == PageLayout.DETAIL)
                val clearance = if (reserveDock) readerClearance else 0.dp
                var wave by remember(controller, controller.page.network) { mutableStateOf<Offset?>(null) }
                webView(Modifier.fillMaxSize()
                    .accountWave(wave, controller.panel != null || keyboard || controller.page.error != null) { wave = null }
                    .glassBackdropSource(accountBackdrop)
                    .windowInsetsPadding(pageInsets).padding(bottom = clearance))
                if (edgeToEdge) SystemBarShades(barInsets)
                Box(Modifier.matchParentSize().windowInsetsPadding(barInsets)) {
                    val state = controller.page
                    // Keep the website unobstructed during navigation, even on slow connections.
                    if (state.error != null) LoadError(state, controller)
                    if (!keyboard && !state.loginVisible && (controller.panel == null || controller.panel is Panel.Actions)) {
                        SettingsButton(controller.edgeToEdge, controller::openSettings)
                    }
                    BrowserBar(controller, keyboard, accountBackdrop, accountMotion) { wave = it }
                }
            }
        }
        PlatformActions(controller, accountMotion)
        AppSettingsPane(controller)
        when (val panel = controller.panel) {
            // Return from a swiped-away editor with a fresh, visible shelf.
            Panel.Saved, Panel.About, is Panel.Editor -> key(panel) { BrowserSheet(controller, panel) }
            is Panel.Reset -> ResetConfirmation(controller, panel.network)
            is Panel.Accounts -> if (panel.naming) SaveAccountDialog(controller)
            null, Panel.Menu, is Panel.Settings, is Panel.Actions -> Unit
        }
    }
}

@Composable
private fun BoxScope.SettingsButton(video: Boolean, open: () -> Unit) {
    IconButton(
        onClick = open,
        modifier = Modifier.align(AbsoluteAlignment.TopLeft).absolutePadding(left = 12.dp, top = 12.dp)
            .size(48.dp).semantics { contentDescription = "打开设置" },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (video) Color.White else MaterialTheme.colorScheme.onSurface
        )
    ) {
        Glyph(Symbol.SETTINGS, Modifier.size(24.dp))
    }
}

@Composable
private fun BoxScope.SystemBarShades(insets: WindowInsets) {
    val padding = insets.asPaddingValues()
    val top = padding.calculateTopPadding()
    val bottom = padding.calculateBottomPadding()
    val shade = Color.Black.copy(alpha = .55f)
    val mid = Color.Black.copy(alpha = .39f)
    if (top > 0.dp) {
        Spacer(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + 24.dp)
            .background(Brush.verticalGradient(0f to shade, .45f to mid, 1f to Color.Transparent)))
    }
    if (bottom > 0.dp) {
        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + 20.dp)
            .background(Brush.verticalGradient(0f to Color.Transparent, .66f to mid, 1f to shade)))
    }
}

@Composable
private fun LoadError(page: PageState, controller: BrowserController) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            PlatformIcon(page.network, Modifier.size(36.dp))
            Spacer(Modifier.height(16.dp))
            Text(page.error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { controller.navigate(Navigation.RELOAD) }) { Text("重试") }
                if (!controller.readingOnly) {
                    OutlinedButton(onClick = { controller.navigate(Navigation.OPEN_EXTERNAL) }) { Text("外部打开") }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.BrowserBar(
    controller: BrowserController, keyboard: Boolean, backdrop: GlassBackdrop?,
    accountMotion: AccountSelectMotion, onSwitched: (Offset) -> Unit
) {
    if (keyboard || controller.panel is Panel.Settings) return

    // The parent already applies system bar and cutout insets. Anchor every site to the same edge.
    BoxWithConstraints(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
        val pinned = controller.dockPlatforms
        val bottom = minOf(glassBarBottom, (maxHeight - GlassBarHeight).coerceAtLeast(0.dp))
        val compact = maxHeight < compactSwitcherHeight
        Box(Modifier.offset(y = -bottom).graphicsLayer {
            alpha = if (compact) 1f - accountMotion.lift else 1f
        }.loginShade(controller.page.loginVisible)) {
            if (pinned.isNotEmpty()) GlassTabBar(
                pinned, controller.page.network, controller::tapPlatform,
                openMenu = if (controller.readingOnly) null else ({ controller.display(Panel.Menu) })
            )
            if (!controller.readingOnly) BrowserMenu(controller)
        }
        if (controller.supportsAccounts && (controller.panel as? Panel.Accounts)?.naming != true) {
            GlassAccountPicker(controller, bottom, backdrop, onSwitched)
        }
    }
}

// Tint only pixels drawn by the bar. Its translucent gaps already show the shaded feed.
private fun Modifier.loginShade(visible: Boolean): Modifier = if (!visible) this else drawWithCache {
    val paint = Paint().apply { colorFilter = ColorFilter.tint(loginShade, BlendMode.SrcAtop) }
    val bounds = size.toRect().inflate(20.dp.toPx())
    onDrawWithContent {
        drawContext.canvas.withSaveLayer(bounds, paint) { drawContent() }
    }
}

@Composable
private fun BrowserMenu(controller: BrowserController) {
    val colors = MaterialTheme.colorScheme
    val page = controller.page
    DropdownMenu(
        expanded = controller.panel == Panel.Menu, onDismissRequest = controller::dismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surface.copy(alpha = .98f),
        modifier = Modifier.width(228.dp), shadowElevation = 12.dp,
        border = BorderStroke(.75.dp, colors.outlineVariant)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, top = 10.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            PlatformIcon(page.network, Modifier.size(17.dp))
            Text(page.host, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            MenuNavigation("后退", Symbol.BACK, page.canBack) { controller.navigate(Navigation.BACK) }
            MenuNavigation("前进", Symbol.FORWARD, page.canForward) { controller.navigate(Navigation.FORWARD) }
            MenuNavigation("刷新网页", Symbol.RELOAD, true) { controller.navigate(Navigation.RELOAD) }
            MenuNavigation("外部打开", Symbol.OPEN, true) { controller.navigate(Navigation.OPEN_EXTERNAL) }
        }
        MenuRule()
        val stored = page.post != null && controller.saved.any { it.link == page.post }
        MenuEntry(if (stored) "编辑当前收藏" else "收藏当前帖子", Symbol.BOOKMARK,
            enabled = page.post != null && controller.ready, filled = stored) {
            controller.display(Panel.Editor(page.post))
        }
        MenuEntry("本机收藏", Symbol.SHELF, enabled = controller.ready) { controller.display(Panel.Saved) }
        MenuRule()
        MenuEntry("重置本站登录", Symbol.RESET) { controller.display(Panel.Reset(page.network)) }
        MenuEntry("关于 Chuan", Symbol.INFO) { controller.display(Panel.About) }
    }
}

@Composable
private fun MenuNavigation(label: String, icon: Symbol, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) {
        Glyph(icon, Modifier.size(21.dp))
    }
}

@Composable
private fun MenuEntry(
    title: String, icon: Symbol, enabled: Boolean = true, filled: Boolean = false, onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(title, fontSize = 15.sp) },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = { Glyph(icon, Modifier.size(20.dp), filled) }
    )
}

@Composable
private fun MenuRule() {
    HorizontalDivider(Modifier.padding(horizontal = 15.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ResetConfirmation(controller: BrowserController, network: Network) {
    AlertDialog(
        onDismissRequest = controller::dismiss, title = { Text("重置 ${network.title} 登录？") },
        text = { Text("清除本站在 Chuan 中的登录状态和网站数据。本机收藏和其他平台的登录状态会保留。") },
        confirmButton = {
            TextButton(onClick = controller::confirmReset) {
                Text("确认重置", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = controller::dismiss) { Text("取消") } }
    )
}
