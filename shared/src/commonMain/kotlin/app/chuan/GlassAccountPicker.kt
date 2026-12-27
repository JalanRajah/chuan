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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Grow from the selected icon without changing the size or position of the dock. */
@Composable
internal fun BoxWithConstraintsScope.GlassAccountPicker(controller: BrowserController, bottom: Dp) {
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
    val width = minOf(272.dp, maxWidth - inset * 2)
    val left = (anchor - width / 2).coerceIn(inset, (maxWidth - width - inset).coerceAtLeast(inset))
    val pivot = ((anchor - left) / width).coerceIn(.08f, .92f)
    val gap = 12.dp
    val above = maxHeight - bottom - GlassBarHeight
    // The dock is draggable. Flip only when there isn't space above it.
    val up = above >= minOf(300.dp, 62.dp * choices.saved.size + 68.dp) || above >= bottom
    val available = ((if (up) above else bottom) - gap - 8.dp).coerceAtLeast(0.dp)
    val y = if (up) -(bottom + GlassBarHeight + gap) else maxHeight - bottom + gap
    val focus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(25.dp)
    val dark = isSystemInDarkTheme()
    val frost = Brush.verticalGradient(listOf(colors.surface.copy(.98f), colors.surface.copy(.93f)))
    val rim = Brush.linearGradient(listOf(Color.White.copy(if (dark) .35f else .96f),
        colors.outlineVariant.copy(.34f), Color.White.copy(if (dark) .12f else .78f)))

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
        }, colors.surface.copy(.84f * (1f - neck)))
    }
    Column(
        Modifier.align(if (up) Alignment.BottomCenter else Alignment.TopCenter)
            .absoluteOffset(x = left + width / 2 - maxWidth / 2, y = y)
            .width(width).heightIn(max = minOf(396.dp, available))
            .graphicsLayer {
                val t = progress.value
                transformOrigin = TransformOrigin(pivot, if (up) 1f else 0f)
                translationY = (if (up) 1 else -1) * (1f - t) * 32.dp.toPx()
                scaleX = .18f + .82f * t
                scaleY = .05f + .95f * t
                alpha = (t * 3f).coerceIn(0f, 1f)
            }
            .shadow(18.dp, shape, clip = false, ambientColor = Color(0x7422354A), spotColor = Color(0x7320324D))
            .clip(shape).background(frost).border(.9.dp, rim, shape)
            .semantics { paneTitle = picker.network.title + " 账号" }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                    controller.dismiss()
                    true
                } else false
            }
            .focusRequester(focus).focusGroup()
            .verticalScroll(rememberScrollState())
            .padding(7.dp)
    ) {
        Column(Modifier.selectableGroup()) {
            choices.saved.forEachIndexed { i, account ->
                key(account.id) {
                    val active = account.id == choices.active
                    val order = if (up) choices.saved.lastIndex - i else i
                    AccountRow(account, i, active, Modifier.graphicsLayer {
                        val t = (progress.value * 1.9f - .19f - minOf(order, 7) * .05f).coerceIn(0f, 1f)
                        alpha = t
                        translationY = (if (up) 1 else -1) * (1 - t) * 10.dp.toPx()
                    }) { controller.chooseAccount(account.id) }
                }
            }
        }
        if (choices.saved.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = 13.dp, vertical = 4.dp),
                color = colors.outlineVariant.copy(.7f))
        }
        val saved = choices.currentSaved
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(18.dp))
            .clickable {
                if (saved) controller.chooseAccount(null) else controller.nameAccount(true)
            }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(38.dp).background(colors.primary.copy(.09f), CircleShape),
                contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides colors.primary) {
                    Glyph(Symbol.ADD, Modifier.size(19.dp))
                }
            }
            Text(if (saved) "添加账号" else "保存当前账号", color = colors.primary, fontSize = 15.sp,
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
    val highlight = if (active) colors.onSurface.copy(.066f) else Color.Transparent
    Row(modifier.fillMaxWidth().heightIn(min = 61.dp).clip(RoundedCornerShape(18.dp))
        .background(highlight)
        .selectable(active, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        val avatar = Modifier.size(38.dp).clip(CircleShape)
        if (account.avatar != null) {
            Image(account.avatar, null, avatar, contentScale = ContentScale.Crop)
        } else {
            Spacer(avatar.background(Brush.radialGradient(avatarTints[index % avatarTints.size])))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(account.nickname, color = colors.onSurface, fontSize = 16.sp, lineHeight = 21.sp,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (label.isNotEmpty()) Text(label, color = colors.onSurfaceVariant.copy(.82f),
                fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val count = account.unread
        val badge = (count ?: 0) > 0
        val text = when {
            count == null -> "—"
            count > 99 -> "99+"
            else -> count.toString()
        }
        Box(Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .background(if (badge) colors.primary else Color.Transparent, CircleShape)
            .padding(horizontal = 6.dp)
            .clearAndSetSemantics {
                contentDescription = if (count == null) "未提供未读数" else "上次查看时未读消息 $text 条"
            }, contentAlignment = Alignment.Center) {
            Text(text, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                color = if (badge) colors.onPrimary else colors.onSurfaceVariant.copy(.76f))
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
