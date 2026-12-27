package app.chuan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserSheet(controller: BrowserController, panel: Panel) {
    val title = when (panel) {
        Panel.Saved -> "本机收藏"
        Panel.About -> "关于 Chuan"
        is Panel.Editor -> when {
            panel.link == null -> "导入链接"
            controller.saved.any { it.link == panel.link } -> "编辑收藏"
            else -> "收藏帖子"
        }
        else -> return
    }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { !controller.busy || it != SheetValue.Hidden })
    ModalBottomSheet(
        onDismissRequest = controller::dismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(modifier = Modifier.height(30.dp)) }
    ) {
        Column(Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(title, modifier = Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = controller::dismiss, enabled = !controller.busy,
                    modifier = Modifier.semantics { contentDescription = "关闭" }) {
                    Glyph(Symbol.CLOSE, Modifier.size(19.dp))
                }
            }
            when (panel) {
                Panel.Saved -> SavedList(controller)
                is Panel.Editor -> Editor(controller, panel)
                Panel.About -> About()
                else -> Unit
            }
        }
    }
}

@Composable
private fun SavedList(controller: BrowserController) {
    val colors = MaterialTheme.colorScheme
    TextButton(
        onClick = { controller.display(Panel.Editor(fromShelf = true)) },
        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 10.dp)
    ) {
        Glyph(Symbol.LINK, Modifier.size(20.dp))
        Spacer(Modifier.width(9.dp))
        Text("导入链接", fontSize = 15.sp)
    }
    if (controller.saved.isEmpty()) {
        Text("还没有收藏。打开单条帖子后，在底栏菜单中选择「收藏当前帖子」。",
            modifier = Modifier.padding(vertical = 16.dp), color = colors.onSurfaceVariant, lineHeight = 24.sp)
    } else {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 464.dp)) {
            items(controller.saved, key = { it.link.url }) { record ->
                HorizontalDivider(color = colors.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { controller.display(Panel.Editor(record.link, fromShelf = true)) }
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlatformIcon(record.link.network, Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(record.link.network.title, color = colors.onSurfaceVariant, fontSize = 13.sp)
                        }
                        Text(record.title.ifBlank { record.link.url.removePrefix("https://") },
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (record.note.isNotBlank()) Text(record.note, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant, fontSize = 14.sp)
                        if (record.tags.isNotBlank()) Text(record.tags, maxLines = 1,
                            color = colors.primary, fontSize = 13.sp, overflow = TextOverflow.Ellipsis)
                    }
                    Glyph(Symbol.FORWARD, Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun Editor(controller: BrowserController, editor: Panel.Editor) {
    var raw by remember { mutableStateOf("") }
    val post = editor.link ?: PostLink.fromShare(raw)
    val existing = controller.saved.firstOrNull { it.link == post }
    val enabled = controller.ready && !controller.busy
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (editor.link == null) {
            OutlinedTextField(
                value = raw, onValueChange = { raw = it.take(4096) }, label = { Text("帖子链接") },
                placeholder = { Text("粘贴 Instagram、X、小红书或抖音链接") }, singleLine = true, enabled = enabled,
                isError = raw.isNotEmpty() && post == null, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(15.dp)
            )
        }
        if (post == null) {
            Text("支持 Instagram、X、小红书和抖音帖子的 HTTPS 完整链接。导入时会移除分享参数。",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 22.sp)
        } else if (controller.ready) {
            key(post) {
                var title by remember { mutableStateOf(existing?.title.orEmpty()) }
                var tags by remember { mutableStateOf(existing?.tags.orEmpty()) }
                var note by remember { mutableStateOf(existing?.note.orEmpty()) }
                var confirm by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlatformIcon(post.network, Modifier.size(21.dp))
                    Text(post.url, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp, lineHeight = 18.sp)
                    if (existing != null) {
                        IconButton(onClick = { controller.open(post) }, enabled = enabled,
                            modifier = Modifier.semantics { contentDescription = "打开原文" }) {
                            Glyph(Symbol.OPEN, Modifier.size(20.dp))
                        }
                    }
                }
                if (editor.link == null && existing != null) {
                    Text("这条链接已收藏，保存会更新原记录。", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                }
                EditorField(title, "标题", SavedLink.TITLE_LIMIT, enabled) { title = it }
                EditorField(tags, "标签", SavedLink.TAGS_LIMIT, enabled) { tags = it }
                EditorField(note, "备注", SavedLink.NOTE_LIMIT, enabled, lines = 3) { note = it }
                Button(
                    onClick = { controller.save(SavedLink(post, title.trim(), tags.trim(), note.trim())) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    enabled = enabled, shape = RoundedCornerShape(16.dp)
                ) {
                    Text(if (existing == null) "保存到收藏" else "保存修改", fontSize = 16.sp)
                }
                if (existing != null) {
                    TextButton(
                        onClick = { if (confirm) controller.remove(post) else confirm = true },
                        enabled = enabled, modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (confirm) "确认删除收藏和备注" else "删除收藏", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorField(
    value: String, label: String, limit: Int, enabled: Boolean, lines: Int = 1, onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= limit) onChange(it) },
        label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = lines + 2,
        modifier = Modifier.fillMaxWidth(), enabled = enabled, shape = RoundedCornerShape(15.dp)
    )
}

@Composable
private fun About() {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Chuan Browser", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("点按或拖动底栏切换网站。再次点按当前图标可回到 Instagram Reels、X 主页、小红书发现页或抖音推荐页。")
        Text("网站分别保留登录状态。帖子链接、标题、标签和备注保存在本机。重置网站登录不会清空收藏。")
        HorizontalDivider()
        Text("开源组件", fontWeight = FontWeight.SemiBold)
        Text("Kotlin  ·  Compose Multiplatform  ·  AndroidX  ·  OkHttp  ·  Okio\nApache License 2.0",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
