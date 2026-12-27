package app.chuan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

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

@Composable
fun BrowserScreen(controller: BrowserController, webView: @Composable (Modifier) -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) night else day) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // The platform view stays mounted across changes to the menu and sheets.
                    webView(Modifier.fillMaxSize())
                    val state = controller.page
                    when {
                        state.error != null -> LoadError(state, controller::navigate)
                        state.waitingForContent -> WaitingForPage(state.network, controller::navigate)
                        state.progress in 1..99 -> LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp),
                            trackColor = Color.Transparent
                        )
                    }
                }
                BrowserBar(controller)
            }
        }
        when (val panel = controller.panel) {
            // Return from a swiped-away editor with a fresh, visible shelf.
            Panel.Saved, Panel.About, is Panel.Editor -> key(panel) { BrowserSheet(controller, panel) }
            is Panel.Reset -> ResetConfirmation(controller, panel.network)
            null, Panel.Menu -> Unit
        }
    }
}

@Composable
private fun BoxScope.WaitingForPage(network: Network, navigate: (Navigation) -> Unit) {
    var slow by remember(network) { mutableStateOf(false) }
    LaunchedEffect(network) {
        delay(12_000)
        slow = true
    }
    // Leave the website visible while waiting. Some sign-in flows involve multiple redirects.
    if (slow) {
        Surface(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(), tonalElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("网页加载较慢", Modifier.weight(1f), fontSize = 14.sp)
                TextButton(onClick = { navigate(Navigation.RELOAD) }) { Text("重试") }
                TextButton(onClick = { navigate(Navigation.OPEN_EXTERNAL) }) { Text("外部打开") }
            }
        }
    }
    LinearProgressIndicator(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp))
}

@Composable
private fun LoadError(page: PageState, navigate: (Navigation) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            PlatformIcon(page.network, Modifier.size(36.dp))
            Spacer(Modifier.height(16.dp))
            Text(page.error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { navigate(Navigation.RELOAD) }) { Text("重试") }
                OutlinedButton(onClick = { navigate(Navigation.OPEN_EXTERNAL) }) { Text("外部打开") }
            }
        }
    }
}

@Composable
private fun BrowserBar(controller: BrowserController) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .68f), thickness = .5.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(85.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        // Keep the tabs centered independently of the menu even on compact screens.
        val available = minOf(maxWidth, 338.dp)
        GlassTabBar(controller.platforms, controller.page.network, controller::select,
            Modifier.width(minOf(188.dp, (available - 110.dp).coerceAtLeast(96.dp))))
        Box(Modifier.width(available), contentAlignment = Alignment.CenterEnd) {
            Box {
                Surface(
                    onClick = { controller.display(Panel.Menu) },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "功能菜单" },
                    shape = CircleShape, border = BorderStroke(1.dp, colors.outlineVariant),
                    shadowElevation = 3.dp, color = colors.surface
                ) {
                    Box(contentAlignment = Alignment.Center) { Glyph(Symbol.MORE, Modifier.size(24.dp)) }
                }
                BrowserMenu(controller)
            }
        }
    }
}

@Composable
private fun BrowserMenu(controller: BrowserController) {
    val colors = MaterialTheme.colorScheme
    val page = controller.page
    DropdownMenu(
        expanded = controller.panel == Panel.Menu, onDismissRequest = controller::dismiss,
        offset = DpOffset(0.dp, 12.dp), shape = RoundedCornerShape(24.dp),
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
