package app.chuan

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

private val fieldHeight = GlassBarHeight
private val fieldShape = RoundedCornerShape(fieldHeight / 2)
private val dropPitch = fieldHeight + 8.dp

/** Compose counterpart of Liquid Glass Search. Search has no WebSession or saved query. */
@Composable
internal fun BoxScope.PlatformSearch(
    editor: DockEditor, sheet: Panel.Settings, dark: Boolean, backdrop: GlassBackdrop?,
    onLocate: () -> Unit
) {
    val active = sheet.platformSearchActive
    val entries = remember(editor, editor.order) { editor.platformEntries() }
    val groups = remember(entries) { entries.map { it.scope }.distinct() }
    var input by remember { mutableStateOf(TextFieldValue()) }
    var scope by remember { mutableStateOf<PlatformScope?>(null) }
    val query = input.text
    val open = active && (query.isNotBlank() || scope != null)
    val matches = remember(entries, query, scope) { entries.matches(query, scope) }
    var cursor by remember(matches) { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }

    fun dismiss() { sheet.platformSearchActive = false }
    fun select(entry: PlatformEntry) {
        dismiss()
        onLocate()
        editor.revealId = entry.icon.id
    }
    fun choose(group: PlatformScope?) {
        scope = group
        cursor = 0
    }
    LaunchedEffect(active) {
        if (!active) {
            input = TextFieldValue()
            scope = null
            if (focused) {
                keyboard?.hide()
                focus.clearFocus()
            }
        }
    }
    if (active) {
        Spacer(Modifier.matchParentSize()
            .semantics {
                contentDescription = "关闭平台搜索"
                onClick { dismiss(); true }
            }
            .pointerInput(Unit) { detectTapGestures { dismiss() } })
    }

    BoxWithConstraints(
        Modifier.align(Alignment.TopCenter).imePadding().padding(start = 18.dp, end = 18.dp, top = 6.dp)
            .widthIn(max = 380.dp).fillMaxWidth(),
        contentAlignment = Alignment.TopStart
    ) {
        val fit = ((maxWidth - 120.dp) / dropPitch).toInt().coerceIn(0, groups.size)
        val drops = groups.take(fit).takeIf { it.size > 1 }.orEmpty()
        var rested by remember { mutableStateOf(false) }
        LaunchedEffect(active, open, drops) {
            rested = false
            if (active && !open && drops.isNotEmpty()) {
                delay(2000)
                rested = true
            }
        }
        val apart = rested && active && !open
        val spread by animateFloatAsState(
            if (apart) 1f else 0f, tween(if (apart) 500 else 248, easing = FastOutSlowInEasing),
            label = "platform search droplets"
        )
        val bodyWidth = maxWidth - dropPitch * drops.size * spread
        // Give the droplets room to merge back into the field before the list expands.
        val showList = open && spread < .65f
        val first = matches.firstOrNull()
        val completion = first?.label?.takeIf {
            query.isNotEmpty() && query.length < it.length && it.startsWith(query, ignoreCase = true)
        }
        val room = maxHeight - fieldHeight - 12.dp
        val ink = LocalContentColor.current
        SearchDrops(drops, spread, apart) { choose(it) }
        Column(
            Modifier.width(bodyWidth).glassBarSurface(clear = true).clip(fieldShape)
                .animateContentSize(spring(dampingRatio = 1f, stiffness = 545f))
        ) {
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().height(fieldHeight)
                    .semantics { contentDescription = "搜索平台" }
                    .onFocusChanged {
                        focused = it.isFocused
                        if (focused) sheet.platformSearchActive = true
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || input.composition != null) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionDown, Key.DirectionUp -> {
                                if (matches.isEmpty()) return@onPreviewKeyEvent false
                                val delta = if (event.key == Key.DirectionDown) 1 else -1
                                cursor = (cursor + delta).mod(matches.size)
                            }
                            Key.Enter, Key.NumPadEnter -> select(matches.getOrNull(cursor) ?: return@onPreviewKeyEvent false)
                            Key.Tab, Key.DirectionRight -> {
                                if (completion == null || event.isShiftPressed || input.selection != TextRange(query.length))
                                    return@onPreviewKeyEvent false
                                input = TextFieldValue(completion, TextRange(completion.length))
                            }
                            Key.Backspace -> {
                                if (query.isNotEmpty() || scope == null) return@onPreviewKeyEvent false
                                choose(null)
                            }
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
                singleLine = true,
                textStyle = TextStyle(color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Color(0xff1281fa)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { matches.getOrNull(cursor)?.let { select(it) } }),
                decorationBox = { text ->
                    Row(
                        Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SearchLens(ink.copy(.66f))
                        scope?.let { ScopeChip(it) { choose(null) } }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text("搜索平台", color = ink.copy(.62f), fontSize = 16.sp, maxLines = 1)
                            } else if (completion != null && input.composition == null) {
                                Completion(query, completion, first.scope)
                            }
                            text()
                        }
                        if (showList) first?.icon?.Icon(Modifier.size(20.dp))
                    }
                }
            )
            if (showList && room > 0.dp) {
                // Keep the input clear. Only the list overlaps the dock and carousel.
                Column(Modifier.fillMaxWidth().clipToBounds().accountGlass(backdrop, dark)) {
                    SearchResults(matches, scope, cursor, room, ::choose, ::select)
                }
            }
        }
    }
}

@Composable
private fun Completion(typed: String, label: String, scope: PlatformScope) {
    val ink = LocalContentColor.current
    Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
        Text(typed, color = Color.Transparent, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(label.drop(typed.length), Modifier.background(ink.copy(.13f), RoundedCornerShape(5.dp)),
            fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(" — " + scope.label, color = ink.copy(.52f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BoxScope.SearchDrops(
    groups: List<PlatformScope>, spread: Float, apart: Boolean, onClick: (PlatformScope) -> Unit
) {
    if (spread <= 0f) return
    groups.forEachIndexed { index, group ->
        // The shell and droplets share the same moving edge until the final 8 dp gap opens.
        val progress = ((spread - .38f - index * .06f) * 2.3f).coerceIn(0f, 1f)
        val trigger = if (apart) Modifier.clickable(role = Role.Button) { onClick(group) }
            .semantics { contentDescription = group.label } else Modifier
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = -dropPitch * (groups.lastIndex - index) * spread)
                .size(fieldHeight).graphicsLayer {
                    scaleX = .8f + .2f * spread
                    scaleY = scaleX
                    alpha = spread
                }.glassBarSurface(clear = true).clip(CircleShape).then(trigger),
            contentAlignment = Alignment.Center
        ) {
            ScopeIcon(group, Modifier.size(20.dp).graphicsLayer {
                alpha = progress
                scaleX = .4f + .6f * progress
                scaleY = scaleX
            })
        }
    }
}

@Composable
private fun SearchResults(
    results: List<PlatformEntry>, scope: PlatformScope?, cursor: Int, room: Dp,
    onScope: (PlatformScope) -> Unit, select: (PlatformEntry) -> Unit
) {
    val ink = LocalContentColor.current
    val groups = results.map { it.scope }.distinct().sorted()
    val showGroups = scope == null && groups.size > 1 && room >= 96.dp
    Spacer(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(ink.copy(.1f)))
    if (showGroups) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            groups.forEach { group -> ScopeChip(group) { onScope(group) } }
        }
    }
    if (results.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(minOf(68.dp, room)), contentAlignment = Alignment.Center) {
            Text("未找到匹配的平台", color = ink.copy(.62f), fontSize = 14.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        return
    }
    val list = rememberLazyListState()
    LaunchedEffect(results, cursor) {
        val info = list.layoutInfo
        val visible = info.visibleItemsInfo.any {
            it.index == cursor && it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
        }
        if (cursor == 0 || !visible) list.scrollToItem(cursor)
    }
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = minOf(320.dp, if (showGroups) room - 38.dp else room))
            .semantics { contentDescription = "平台搜索结果" },
        state = list, contentPadding = PaddingValues(6.dp)
    ) {
        itemsIndexed(results, key = { _, result -> result.icon.id }) { index, result ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (cursor == index) ink.copy(.09f) else Color.Transparent)
                    .clickable(role = Role.Button) { select(result) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                result.icon.Icon(Modifier.size(20.dp))
                Text(result.label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (scope == null) Text(result.scope.label, fontSize = 12.sp, color = ink.copy(.56f))
            }
        }
    }
}

@Composable
private fun ScopeChip(scope: PlatformScope, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 28.dp).clip(CircleShape).background(LocalContentColor.current.copy(.1f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ScopeIcon(scope, Modifier.size(14.dp))
        Text(scope.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun ScopeIcon(scope: PlatformScope, modifier: Modifier) {
    val ink = LocalContentColor.current
    when (scope) {
        PlatformScope.PINNED -> Glyph(Symbol.CHECK, modifier)
        PlatformScope.AVAILABLE -> Glyph(Symbol.ADD, modifier)
        PlatformScope.SAMPLES -> Canvas(modifier) {
            val unit = size.minDimension / 24
            drawRoundRect(ink, Offset(3 * unit, 3 * unit), Size(18 * unit, 18 * unit),
                CornerRadius(3 * unit), style = Stroke(2 * unit))
            drawLine(ink, Offset(3 * unit, center.y), Offset(21 * unit, center.y), 2 * unit)
            drawLine(ink, Offset(center.x, 3 * unit), Offset(center.x, 21 * unit), 2 * unit)
        }
    }
}

@Composable
private fun SearchLens(ink: Color) {
    Canvas(Modifier.size(18.dp)) {
        val unit = size.minDimension / 24
        drawCircle(ink, 7 * unit, Offset(11 * unit, 11 * unit), style = Stroke(2 * unit))
        drawLine(ink, Offset(16 * unit, 16 * unit), Offset(20 * unit, 20 * unit), 2 * unit, StrokeCap.Round)
    }
}
