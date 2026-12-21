package top.haicube.hcl.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import net.millida.launcher.core.skins.MsCape
import top.haicube.hcl.desktop.DesktopCapeState
import top.haicube.hcl.desktop.LauncherController
import top.haicube.hcl.desktop.data.DesktopAccount
import top.haicube.hcl.desktop.data.DesktopAccountKind
import top.haicube.hcl.desktop.data.SkinVariant
import top.haicube.hcl.desktop.ui.Badge
import top.haicube.hcl.desktop.ui.ConfirmDialog
import top.haicube.hcl.desktop.ui.HclCard
import top.haicube.hcl.desktop.ui.Skin3DRenderer
import top.haicube.hcl.desktop.ui.SkinImages

private const val SKIN_INITIAL_YAW = -24f
private const val SKIN_INITIAL_BACK_YAW = 204f
private const val SKIN_INITIAL_PITCH = 4f
private const val SKIN_DRAG_RENDER_SCALE = 0.62f

private enum class SkinPreviewMode {
    THREE_D,
    TWO_D,
}

private data class SkinViewState(
    val yaw: Float,
    val pitch: Float,
    val dragging: Boolean,
)

private data class SkinPreviewKey(
    val accountId: String,
    val path: String,
    val modified: Long,
    val capePath: String,
    val capeModified: Long,
    val capeRevision: Long,
    val variant: SkinVariant,
    val revision: Long,
)

@Composable
fun AccountSkinScreen(
    controller: LauncherController,
    account: DesktopAccount,
    skinRevision: Long,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回账号",
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "皮肤与披风",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "当前账号 · ${account.nick}，可切换 2D 展开图 / 3D 预览，3D 模式下按住模型拖动旋转。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        AccountSkinPanel(controller, account, skinRevision)
    }
}

@Composable
fun AccountSkinPanel(
    controller: LauncherController,
    account: DesktopAccount,
    skinRevision: Long,
    modifier: Modifier = Modifier,
) {
    val skinFile = runCatching { controller.skinFileFor(account) }.getOrNull()
    val hasSkin = skinFile?.isFile == true
    val autoOfficialSkin = account.kind == DesktopAccountKind.MICROSOFT && account.autoSkin
    val capeStates by controller.capeStates.collectAsState()
    val capeState = capeStates[account.id] ?: DesktopCapeState()
    val activeCape = capeState.activeCape
    val activeCapeFile = activeCape?.let { cape ->
        runCatching { controller.capeFileFor(account, cape.id) }.getOrNull()
    }
    var confirmMicrosoftImport by remember { mutableStateOf(false) }
    var previewMode by remember(account.id) { mutableStateOf(SkinPreviewMode.THREE_D) }
    var showCape by remember(account.id) { mutableStateOf(true) }
    val sourceLabel = when {
        account.kind == DesktopAccountKind.MICROSOFT && account.autoSkin && hasSkin ->
            "Microsoft 官方皮肤（自动同步）"
        hasSkin -> "自定义皮肤"
        else -> "默认皮肤：${account.skinVariant.label}"
    }
    val modified = runCatching {
        skinFile?.takeIf { it.isFile }?.lastModified() ?: 0L
    }.getOrDefault(0L)
    val capeModified = runCatching {
        activeCapeFile?.takeIf { it.isFile }?.lastModified() ?: 0L
    }.getOrDefault(0L)
    LaunchedEffect(account.id, account.kind) {
        if (account.kind == DesktopAccountKind.MICROSOFT) {
            controller.refreshMicrosoftCapes(account.id)
        }
    }
    val previewKey = SkinPreviewKey(
        accountId = account.id,
        path = skinFile?.absolutePath.orEmpty(),
        modified = modified,
        capePath = activeCapeFile?.absolutePath.orEmpty(),
        capeModified = capeModified,
        capeRevision = capeState.revision,
        variant = account.skinVariant,
        revision = skinRevision,
    )
    val modelState = produceState<Skin3DRenderer.Skin3DModel?>(
        initialValue = null,
        key1 = previewKey,
    ) {
        value = withContext(Dispatchers.Default) {
            val cape = activeCapeFile
                ?.takeIf { it.isFile }
                ?.let { file -> runCatching { SkinImages.decodeSkin(file) }.getOrNull() }
            val custom = skinFile
                ?.takeIf { it.isFile }
                ?.let { file -> runCatching { SkinImages.decodeSkin(file) }.getOrNull() }
            val selected = custom?.let { image ->
                runCatching { Skin3DRenderer.buildModel(image, account.skinVariant, cape) }.getOrNull()
            }
            selected ?: SkinImages.defaultSkin(account.skinVariant)?.let { image ->
                runCatching { Skin3DRenderer.buildModel(image, account.skinVariant, cape) }.getOrNull()
            }
        }
    }
    val textureState = produceState<ImageBitmap?>(
        initialValue = null,
        key1 = previewKey,
    ) {
        value = withContext(Dispatchers.Default) {
            val custom = skinFile
                ?.takeIf { it.isFile }
                ?.let { file -> runCatching { SkinImages.decodeSkin(file) }.getOrNull() }
            (custom ?: SkinImages.defaultSkin(account.skinVariant))?.toComposeImageBitmap()
        }
    }

    HclCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier.width(300.dp).height(390.dp),
                ) {
                    if (previewMode == SkinPreviewMode.THREE_D) {
                        Skin3DPreview(
                            model = modelState.value,
                            accountId = account.id,
                            capeActive = activeCape != null,
                            showCape = showCape,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    } else {
                        Skin2DPreview(
                            texture = textureState.value,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                previewMode = if (previewMode == SkinPreviewMode.THREE_D) {
                                    SkinPreviewMode.TWO_D
                                } else {
                                    SkinPreviewMode.THREE_D
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(
                                if (previewMode == SkinPreviewMode.THREE_D) "2D 展开图" else "3D 预览",
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "显示披风",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = activeCape != null && showCape,
                            onCheckedChange = { showCape = it },
                            enabled = activeCape != null && previewMode == SkinPreviewMode.THREE_D,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(390.dp),
                ) {
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (autoOfficialSkin) "手臂模型 · 自动" else "手臂模型",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkinVariant.entries.forEach { variant ->
                            SkinModelChoice(
                                variant = variant,
                                selected = account.skinVariant == variant,
                                enabled = !autoOfficialSkin,
                                onClick = {
                                    controller.setAccountSkinModel(account.id, variant)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            if (account.kind == DesktopAccountKind.MICROSOFT) {
                                confirmMicrosoftImport = true
                            } else {
                                chooseSkinFile(skinFile)?.let { chosen ->
                                    controller.importAccountSkin(account.id, chosen)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("选择皮肤文件…")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { controller.clearAccountSkin(account.id) },
                        enabled = hasSkin,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("使用默认皮肤")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val image = runCatching {
                                (skinFile?.takeIf { it.isFile }?.let(SkinImages::decodeSkin))
                                    ?: SkinImages.defaultSkin(account.skinVariant)
                            }.getOrNull()
                            if (image == null) {
                                controller.notifyUser("没有可保存的皮肤")
                            } else {
                                val target = runCatching { chooseSkinSaveFile(account.nick) }
                                    .onFailure {
                                        controller.notifyUser("保存皮肤失败：${it.message ?: "未知错误"}")
                                    }
                                    .getOrNull()
                                if (target != null) {
                                    runCatching { target.writeBytes(SkinImages.toPngBytes(image)) }
                                        .onSuccess {
                                            controller.notifyUser("皮肤已保存：${target.absolutePath}")
                                        }
                                        .onFailure {
                                            controller.notifyUser("保存皮肤失败：${it.message ?: "未知错误"}")
                                        }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保存皮肤到本地")
                    }
                    if (
                        account.kind == DesktopAccountKind.MICROSOFT &&
                        hasSkin &&
                        !account.autoSkin
                    ) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = { controller.uploadLocalMicrosoftSkin(account.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("上传到 Minecraft 账号")
                        }
                    }
                    if (account.kind == DesktopAccountKind.MICROSOFT) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = { controller.restoreMicrosoftSkin(account.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("同步 Microsoft 官方皮肤")
                        }
                    }
                }
            }
        }
    }
    if (account.kind == DesktopAccountKind.MICROSOFT) {
        Spacer(Modifier.height(16.dp))
        OfficialCapePanel(controller, account, capeState)
    }
    if (confirmMicrosoftImport) {
        ConfirmDialog(
            title = "同步到 Minecraft 账号",
            message = "导入后会同时更新这个 Microsoft 账号的 Minecraft 官方皮肤，其他玩家也会看到。",
            confirmLabel = "继续",
            onConfirm = {
                confirmMicrosoftImport = false
                chooseSkinFile(skinFile)?.let { chosen ->
                    controller.importAccountSkin(account.id, chosen)
                }
            },
            onDismiss = { confirmMicrosoftImport = false },
        )
    }
}

@Composable
private fun OfficialCapePanel(
    controller: LauncherController,
    account: DesktopAccount,
    state: DesktopCapeState,
) {
    val updating = state.loading || state.busyCapeId != null
    HclCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "披风",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.width(8.dp))
                Badge("官方")
                Spacer(Modifier.weight(1f))
                if (updating) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp).size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
                TextButton(
                    onClick = { controller.refreshMicrosoftCapes(account.id) },
                    enabled = !updating,
                ) {
                    Text("刷新")
                }
            }
            Text(
                text = "来自 Microsoft 账号的官方披风。切换或卸下后会立即更新到账号，其他玩家也能看到。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (state.loading && state.capes.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取官方披风…", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                state.error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (state.capes.isEmpty()) {
                    Text(
                        text = when {
                            state.loaded && state.error == null -> "此账号还没有可用的官方披风。"
                            !state.loaded && state.error == null -> "正在读取官方披风…"
                            else -> "无法读取官方披风，请点击“刷新”重试。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.capes.forEach { cape ->
                            CapeRow(
                                controller = controller,
                                account = account,
                                cape = cape,
                                file = runCatching { controller.capeFileFor(account, cape.id) }.getOrNull(),
                                enabled = !updating,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapeRow(
    controller: LauncherController,
    account: DesktopAccount,
    cape: MsCape,
    file: File?,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CapeThumbnail(
            file = file,
            modifier = Modifier.width(48.dp).height(77.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = cape.alias.ifBlank { "官方披风" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (cape.active) {
                Spacer(Modifier.height(4.dp))
                Badge("使用中")
            }
        }
        if (cape.active) {
            OutlinedButton(
                onClick = { controller.selectMicrosoftCape(account.id, null) },
                enabled = enabled,
            ) {
                Text("卸下")
            }
        } else {
            Button(
                onClick = { controller.selectMicrosoftCape(account.id, cape.id) },
                enabled = enabled,
            ) {
                Text("使用")
            }
        }
    }
}

@Composable
private fun CapeThumbnail(file: File?, modifier: Modifier = Modifier) {
    val modified = runCatching { file?.takeIf { it.isFile }?.lastModified() ?: 0L }.getOrDefault(0L)
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = file?.absolutePath.orEmpty(),
        key2 = modified,
    ) {
        value = if (file?.isFile == true) {
            withContext(Dispatchers.IO) {
                SkinImages.decodeSkin(file)
                    ?.let(SkinImages::capeFace)
                    ?.toComposeImageBitmap()
            }
        } else {
            null
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "披风缩略图",
                modifier = Modifier.fillMaxSize(),
                filterQuality = FilterQuality.None,
            )
        } else {
            Text(
                text = "—",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SkinModelChoice(
    variant: SkinVariant,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier,
    ) {
        Text(
            text = if (variant == SkinVariant.ALEX) "艾利克斯 · 纤细" else "史蒂夫 · 经典",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun Skin3DPreview(
    model: Skin3DRenderer.Skin3DModel?,
    accountId: String,
    capeActive: Boolean,
    showCape: Boolean,
    modifier: Modifier = Modifier,
) {
    val initialYaw = if (capeActive) SKIN_INITIAL_BACK_YAW else SKIN_INITIAL_YAW
    var yaw by remember(accountId, capeActive) { mutableFloatStateOf(initialYaw) }
    var pitch by remember(accountId, capeActive) { mutableFloatStateOf(SKIN_INITIAL_PITCH) }
    var dragging by remember(accountId) { mutableStateOf(false) }
    var preview by remember(accountId) { mutableStateOf<ImageBitmap?>(null) }
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val shape = RoundedCornerShape(26.dp)
        LaunchedEffect(model, widthPx, heightPx, showCape) {
            val current = model ?: return@LaunchedEffect
            snapshotFlow { SkinViewState(yaw, pitch, dragging) }
                .conflate()
                .collect { view ->
                    val renderScale = if (view.dragging) SKIN_DRAG_RENDER_SCALE else 1f
                    val renderWidth = (widthPx * renderScale).roundToInt().coerceAtLeast(1)
                    val renderHeight = (heightPx * renderScale).roundToInt().coerceAtLeast(1)
                    preview = withContext(Dispatchers.Default) {
                        Skin3DRenderer.render(
                            current,
                            renderWidth,
                            renderHeight,
                            view.yaw,
                            view.pitch,
                            showCape,
                        ).toComposeImageBitmap()
                    }
                }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        center = Offset(widthPx * 0.5f, heightPx * 0.40f),
                        radius = heightPx * 0.82f,
                    ),
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    shape = shape,
                )
                .pointerInput(accountId) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dragAmount ->
                        change.consume()
                        yaw += dragAmount.x * 0.55f
                        pitch = (pitch + dragAmount.y * 0.28f).coerceIn(-42f, 42f)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = preview
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "3D 皮肤预览，可按住拖动旋转",
                    modifier = Modifier.fillMaxSize(),
                    filterQuality = if (dragging) FilterQuality.Low else FilterQuality.Medium,
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(34.dp),
                    strokeWidth = 3.dp,
                )
            }
            Surface(
                onClick = {
                    yaw = initialYaw
                    pitch = SKIN_INITIAL_PITCH
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "重置视角",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(9.dp).size(18.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = "拖动旋转",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun Skin2DPreview(
    texture: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val shape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        center = Offset(widthPx * 0.5f, heightPx * 0.40f),
                        radius = heightPx * 0.82f,
                    ),
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (texture != null) {
                Image(
                    bitmap = texture,
                    contentDescription = "2D 皮肤展开图",
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(34.dp),
                    strokeWidth = 3.dp,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = "2D 皮肤展开图",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                )
            }
        }
    }
}

private fun chooseSkinFile(current: File?): File? {
    val start = current?.parentFile?.takeIf { it.isDirectory }
        ?: File(System.getProperty("user.home"))
    val chooser = JFileChooser(start).apply {
        dialogTitle = "选择 Minecraft 皮肤 PNG"
        fileSelectionMode = JFileChooser.FILES_ONLY
        isAcceptAllFileFilterUsed = false
        fileFilter = FileNameExtensionFilter("Minecraft 皮肤 PNG (*.png)", "png")
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else {
        null
    }
}

private fun chooseSkinSaveFile(accountNick: String): File? {
    val home = File(System.getProperty("user.home"))
    val downloads = File(home, "Downloads").takeIf { it.isDirectory } ?: home
    val safeNick = accountNick.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .trim()
        .ifBlank { "skin" }
    val chooser = JFileChooser(downloads).apply {
        dialogTitle = "保存皮肤到本地"
        fileSelectionMode = JFileChooser.FILES_ONLY
        isAcceptAllFileFilterUsed = false
        fileFilter = FileNameExtensionFilter("Minecraft 皮肤 PNG (*.png)", "png")
        selectedFile = File(downloads, "$safeNick-skin.png")
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
    val selected = chooser.selectedFile
    return if (selected.name.lowercase().endsWith(".png")) {
        selected
    } else {
        File(selected.parentFile, selected.name + ".png")
    }
}
