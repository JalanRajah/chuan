package app.chuan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val maxSavedRows = 5
private val rowHeight = 48.dp
private val pickerPadding = 5.dp
private val rowShape = RoundedCornerShape(16.dp)
private val avatarSize = 28.dp
private val dividerSpace = 5.dp

/** Grow from the selected icon without changing the size or position of the dock. */
@Composable
internal fun BoxWithConstraintsScope.GlassAccountPicker(
    controller: BrowserController, bottom: Dp, backdrop: AccountBackdrop?, onSwitched: (Offset) -> Unit
) {
    val open = controller.panel as? Panel.Accounts
    var retained by remember { mutableStateOf<Panel.Accounts?>(null) }
    // Start at the size of the pressed lens. The first draw already gives feedback
    // even when the next animation frame has to wait for the underlying WebView.
    val lens = .10f
    val progress = remember { Animatable(lens) }
    LaunchedEffect(open) {
        if (open != null) {
            retained = open
            progress.animateTo(1f, spring(.76f, 830f))
        } else if (retained != null) {
            progress.animateTo(0f, tween(165))
            retained = null
            progress.snapTo(lens)
        }
    }
    val picker = open ?: retained ?: return
    val choices = picker.choices ?: return
    val count = controller.platforms.size
    val index = controller.platforms.indexOf(picker.network)
    val slot = if (LocalLayoutDirection.current == LayoutDirection.Rtl) count - 1 - index else index
    val anchor = maxWidth / 2 + tabWidth * (slot - (count - 1) / 2f)
    val inset = minOf(14.dp, maxWidth / 4)
    // Match the four-tab dock at normal font size, with room for larger text.
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    val width = minOf(214.dp * fontScale, maxWidth - inset * 2)
    val left = (anchor - width / 2).coerceIn(inset, (maxWidth - width - inset).coerceAtLeast(inset))
    val pivot = ((anchor - left) / width).coerceIn(.08f, .92f)
    val gap = 9.dp
    val above = maxHeight - bottom - GlassBarHeight
    // The dock is draggable. Flip only when there isn't space above it.
    val rows = choices.saved.size.coerceAtMost(maxSavedRows)
    val heightLimit = rowHeight * (maxSavedRows + 1) + pickerPadding * 2 + dividerSpace
    val needed = rowHeight * (rows + 1) + pickerPadding * 2 + if (rows > 0) dividerSpace else 0.dp
    val up = above >= needed + gap + 8.dp || above >= bottom
    val available = ((if (up) above else bottom) - gap - 8.dp).coerceAtLeast(0.dp)
    val y = if (up) -(bottom + GlassBarHeight + gap) else maxHeight - bottom + gap
    val focus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(21.dp)
    val dark = isSystemInDarkTheme()
    val actionInk = if (dark) Color(0xFFC5DEFF) else Color(0xFF103FA5)
    val rim = remember(dark) {
        Brush.linearGradient(
            0f to Color.White.copy(if (dark) .54f else .95f),
            .35f to Color.White.copy(if (dark) .14f else .40f),
            .68f to Color.White.copy(if (dark) .07f else .17f),
            1f to Color.White.copy(if (dark) .34f else .80f)
        )
    }

    Box(Modifier.matchParentSize().clickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null,
        onClickLabel = "关闭账号列表", onClick = controller::dismiss
    ).drawBehind { drawRect(Color.Black.copy(.07f * progress.value.coerceIn(0f, 1f))) })
    // A short bridge joins the two surfaces only while they separate.
    Canvas(Modifier.align(if (up) Alignment.BottomCenter else Alignment.TopCenter)
        .absoluteOffset(x = anchor - maxWidth / 2, y = if (up) y + gap + 5.dp else y - gap - 5.dp)
        .size(50.dp, gap + 10.dp)) {
        val phase = progress.value.coerceIn(0f, 1f)
        if (phase <= 0f || phase >= .72f) return@Canvas
        val neck = phase / .72f
        val w = size.width
        val h = size.height
        val middle = w * (.25f + .4f * neck)
        drawPath(Path().apply {
            moveTo(0f, 0f)
            cubicTo(middle, h * .4f, middle, h * .6f, 0f, h)
            lineTo(w, h)
            cubicTo(w - middle, h * .6f, w - middle, h * .4f, w, 0f)
            close()
        }, colors.surface.copy(.58f * (1f - neck)))
    }
    Column(
        Modifier.align(if (up) Alignment.BottomCenter else Alignment.TopCenter)
            .absoluteOffset(x = left + width / 2 - maxWidth / 2, y = y)
            .width(width).heightIn(max = minOf(heightLimit, available))
            .graphicsLayer {
                val t = progress.value
                transformOrigin = TransformOrigin(pivot, if (up) 1f else 0f)
                translationY = (if (up) 1 else -1) * (1f - t) * 32.dp.toPx()
                scaleX = .18f + .82f * t
                scaleY = .05f + .95f * t
                alpha = (t * 3f).coerceIn(0f, 1f)
            }
            .shadow(12.dp, shape, clip = false, ambientColor = Color(0x5222354A), spotColor = Color(0x6320324D))
            .clip(shape).accountGlass(backdrop, dark).border(.8.dp, rim, shape)
            .semantics { paneTitle = picker.network.title + " 账号" }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                    controller.dismiss()
                    true
                } else false
            }
            .focusRequester(focus).focusGroup()
            .verticalScroll(rememberScrollState())
            .padding(pickerPadding)
    ) {
        Column(Modifier.selectableGroup()) {
            choices.saved.forEachIndexed { i, account ->
                key(account.id) {
                    val active = account.id == choices.active
                    val order = if (up) choices.saved.lastIndex - i else i
                    var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    AccountRow(account, i, active, Modifier.graphicsLayer {
                        val t = (progress.value * 1.9f - .19f - minOf(order, 7) * .05f).coerceIn(0f, 1f)
                        alpha = t
                        translationY = (if (up) 1 else -1) * (1 - t) * 10.dp.toPx()
                    }.onGloballyPositioned { row = it }) {
                        // Measure before dismissing: the dock can move, flip the card or scroll its rows.
                        val center = row?.takeIf { it.isAttached }?.boundsInRoot()?.center
                        if (controller.chooseAccount(account.id) && center != null) onSwitched(center)
                    }
                }
            }
        }
        if (choices.saved.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(dividerSpace).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center) {
                HorizontalDivider(thickness = Dp.Hairline, color = colors.onSurface.copy(.14f))
            }
        }
        val saved = choices.currentSaved
        Row(Modifier.fillMaxWidth().heightIn(min = rowHeight).clip(rowShape)
            .clickable {
                if (saved) controller.chooseAccount(null) else controller.nameAccount(true)
            }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(avatarSize).background(colors.primary.copy(.10f), CircleShape),
                contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides actionInk) {
                    Glyph(Symbol.ADD, Modifier.size(16.dp))
                }
            }
            Text(if (saved) "添加账号" else "保存当前账号", color = actionInk, fontSize = 14.sp,
                fontWeight = FontWeight.Medium)
        }
    }
    LaunchedEffect(picker) { focus.requestFocus() }
}

private val avatarTints = listOf(
    listOf(0xFFD142CE, 0xFFE971CA, 0xFFFFBF62),
    listOf(0xFF2854D7, 0xFF4BA2ED, 0xFF91E9EF),
    listOf(0xFF18948B, 0xFF4FCDAB, 0xFFD3EE86),
    listOf(0xFFF33551, 0xFFFF8879, 0xFFFFDB9A)
).map { row -> row.map { Color(it) } }

@Composable
private fun AccountRow(account: LocalAccount, index: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = account.handle.ifBlank { if (active) "当前账号" else "" }
    val highlight = if (active) colors.primary.copy(.11f) else Color.Transparent
    Row(modifier.fillMaxWidth().heightIn(min = rowHeight).clip(rowShape)
        .background(highlight)
        .selectable(active, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val avatar = Modifier.size(avatarSize).drawBehind {
            if (active) drawCircle(colors.primary, size.minDimension / 2 + 2.dp.toPx(),
                style = Stroke(1.5.dp.toPx()))
        }.clip(CircleShape)
        if (account.avatar != null) {
            Image(account.avatar, null, avatar, contentScale = ContentScale.Crop)
        } else {
            Spacer(avatar.background(Brush.radialGradient(avatarTints[index % avatarTints.size])))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(account.nickname, color = colors.onSurface, fontSize = 14.sp, lineHeight = 18.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (label.isNotEmpty()) Text(label, color = colors.onSurface.copy(.79f),
                fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val count = account.unread
        val badge = (count ?: 0) > 0
        val text = when {
            count == null -> "—"
            count > 99 -> "99+"
            else -> count.toString()
        }
        Box(Modifier.defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
            .background(if (badge) colors.primary else Color.Transparent, CircleShape)
            .padding(horizontal = 5.dp)
            .clearAndSetSemantics {
                contentDescription = if (count == null) "未提供未读数" else "上次查看时未读消息 $text 条"
            }, contentAlignment = Alignment.Center) {
            Text(text, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (badge) colors.onPrimary else colors.onSurface.copy(.75f))
        }
    }
}

@Composable
internal fun SaveAccountDialog(controller: BrowserController) {
    var nickname by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = { controller.nameAccount(false) }) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.width(320.dp).background(colors.surface.copy(.98f), RoundedCornerShape(25.dp))
            .padding(start = 21.dp, top = 22.dp, end = 21.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("保存 " + controller.page.network.title + " 账号", fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            OutlinedTextField(
                nickname, { if (it.length <= 32) nickname = it },
                Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true, placeholder = { Text("本机昵称") }, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { controller.saveAccount(nickname) })
            )
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { controller.nameAccount(false) }) { Text("取消") }
                Button(onClick = { controller.saveAccount(nickname) }, enabled = nickname.isNotBlank()) {
                    Text("保存")
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
