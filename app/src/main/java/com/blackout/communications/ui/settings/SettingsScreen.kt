package com.blackout.communications.ui.settings

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blackout.communications.BuildConfigInfo
import com.blackout.communications.CommunicationsApp
import com.blackout.communications.ScreenGuard
import com.blackout.communications.backup.Backup
import com.blackout.communications.backup.BackupReminder
import com.blackout.communications.data.Appearance
import com.blackout.communications.data.ColorSlot
import com.blackout.communications.data.IconStyle
import com.blackout.communications.data.Palette
import com.blackout.communications.data.StartTab
import com.blackout.communications.data.TextSize
import com.blackout.communications.data.ThemeMode
import com.blackout.communications.settings.AppIcon
import com.blackout.communications.settings.IconGlyph
import com.blackout.communications.ui.components.ColorPickerDialog
import com.blackout.communications.ui.components.InfoCard
import com.blackout.communications.ui.components.Swatch
import com.blackout.communications.ui.theme.AppColors
import com.blackout.communications.ui.theme.ThemeState
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val TabNames = listOf("Contacts", "Chats", "Calls", "Settings")

@Composable
fun SettingsScreen(
    onOpenCallSettings: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenSpeedDial: () -> Unit,
    scrollToBackup: Boolean = false,
) {
    val context = LocalContext.current
    val app = context.applicationContext as CommunicationsApp
    val scope = rememberCoroutineScope()
    val a = ThemeState.appearance
    fun update(change: (Appearance) -> Appearance) = app.updateAppearance(change)

    var themeDialog by remember { mutableStateOf(false) }
    var sizeDialog by remember { mutableStateOf(false) }
    var startDialog by remember { mutableStateOf(false) }
    var checkDialog by remember { mutableStateOf(false) }
    var callCheckDialog by remember { mutableStateOf(false) }
    var editTab by remember { mutableStateOf("Contacts") }
    var pickSlot by remember { mutableStateOf<ColorSlot?>(null) }
    var pickIcon by remember { mutableStateOf(0) } // 1 = main color, 2 = second color
    var pictureFor by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var lastBackup by remember { mutableStateOf(BackupReminder.lastBackup(context)) }
    var folderName by remember { mutableStateOf(Backup.folderName(context)) }
    var exportDialog by remember { mutableStateOf(false) }
    var importFile by remember { mutableStateOf<android.net.Uri?>(null) }
    var importNote by remember { mutableStateOf<String?>(null) }
    fun runExport(pass: CharArray?) = scope.launch {
        busy = true
        val r = Backup.exportAll(context, pass)
        pass?.fill(' ')
        busy = false
        lastBackup = BackupReminder.lastBackup(context)
        Toast.makeText(
            context,
            r.error ?: ("Backed up ${r.contacts} contacts, ${r.messages} messages and ${r.calls} calls" + if (pass != null) ", encrypted." else ", NOT encrypted."),
            Toast.LENGTH_LONG,
        ).show()
    }
    fun runImport(file: android.net.Uri, pass: CharArray?) = scope.launch {
        busy = true
        val msg = Backup.import(context, file, pass)
        pass?.fill(' ')
        busy = false
        if (msg == Backup.NEEDS_PASSPHRASE) { importNote = null; importFile = file }
        else if (pass != null && msg.startsWith("Wrong passphrase")) { importNote = msg; importFile = file }
        else { importFile = null; importNote = null; Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
    }

    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val key = pictureFor ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            val path = app.fileStore.saveBackground(uri, "${key}_${UUID.randomUUID()}")
            if (path != null) update { cur ->
                cur.pictures[key]?.let { File(it).delete() }
                cur.copy(pictures = cur.pictures + (key to path))
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { Backup.setFolder(context, tree); folderName = Backup.folderName(context) }
    }
    val pickImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) runImport(file, null)
    }

    // Five groups: the main list shows only these; tapping one opens its settings.
    var group by rememberSaveable { mutableStateOf<String?>(if (scrollToBackup) "Backup" else null) }
    LaunchedEffect(scrollToBackup) { if (scrollToBackup) group = "Backup" }
    androidx.activity.compose.BackHandler(enabled = group != null) { group = null }
    val scroll = rememberScrollState()
    LaunchedEffect(group) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 12.dp)) {
        Row(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (group != null) IconButton(onClick = { group = null }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to Settings")
            }
            Text(group ?: "Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp))
        }

        if (group == null) {
            InfoCard {
                SettingsGroups.forEachIndexed { i, (name, summary) ->
                    if (i > 0) Divider()
                    GroupRow(name, summary) { group = name }
                }
            }
        }

        // ------------------------------------------------ Look
        if (group == "Look") Section("Appearance") {
            Row1("Theme", a.theme.label) { themeDialog = true }
            Divider()
            CheckRow("Use same colors for all tabs", a.sameForAllTabs) { v -> update { it.copy(sameForAllTabs = v) } }
            if (!a.sameForAllTabs) {
                Text("Editing colors for:", fontSize = 13.sp, color = AppColors.SubText, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TabNames.forEach { t -> SmallChip(t, editTab == t) { editTab = t } }
                }
            }
            val palette = if (a.sameForAllTabs) a.palette else a.tabPalettes[editTab] ?: a.palette
            ColorSlot.entries.forEach { slot ->
                Divider()
                val c = palette.colors[slot]?.let { Color(it) } ?: themeColor(slot)
                Row(Modifier.fillMaxWidth().clickable { pickSlot = slot }.heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(slot.label, fontSize = 15.sp)
                        if (palette.colors[slot] == null) Text("Theme color", fontSize = 12.sp, color = AppColors.SubText)
                    }
                    Swatch(c)
                }
            }
            Divider()
            Text("Background picture", fontSize = 15.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            RadioRow("One picture for the whole app", !a.picturePerTab) { update { it.copy(picturePerTab = false) } }
            RadioRow("A different picture for each tab", a.picturePerTab) { update { it.copy(picturePerTab = true) } }
            (if (a.picturePerTab) TabNames else listOf("all")).forEach { key ->
                val label = if (key == "all") "Picture" else "$key picture"
                val has = a.pictures[key] != null
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { pictureFor = key; pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(if (has) "Change" else "Choose", color = AppColors.AccentInk)
                    }
                    if (has) TextButton(onClick = {
                        update { cur -> cur.pictures[key]?.let { File(it).delete() }; cur.copy(pictures = cur.pictures - key) }
                    }) { Text("Remove", color = AppColors.SubText) }
                }
            }
            Text("Dim the picture so text stays readable", fontSize = 13.sp, color = AppColors.SubText, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
            Slider(
                value = a.dim, onValueChange = { v -> update { it.copy(dim = v) } }, valueRange = 0f..0.85f,
                colors = SliderDefaults.colors(thumbColor = AppColors.Accent, activeTrackColor = AppColors.Accent),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Divider()
            Row1("Text size", a.textSize.label) { sizeDialog = true }
            Divider()
            Row(Modifier.fillMaxWidth().clickable {
                update { it.copy(palette = Palette(), tabPalettes = emptyMap()) }
                Toast.makeText(context, "Colors reset", Toast.LENGTH_SHORT).show()
            }.heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Reset to default colors", color = AppColors.AccentInk, fontSize = 15.sp)
            }
        }

        if (group == "Look") Section("App icon") {
            // Live preview of your icon, as it will look on the home screen.
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val preview = remember(a.iconStyle, a.iconColor, a.iconColor2) {
                    AppIcon.render(context, IconGlyph.Main, a.iconStyle, a.iconColor, a.iconColor2, 288).asImageBitmap()
                }
                Image(preview, "Your app icon", modifier = Modifier.size(84.dp).clip(CircleShape))
                Column(Modifier.padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Style ${a.iconStyle.name} · ${a.iconStyle.label}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(a.iconStyle.description, fontSize = 13.sp, color = AppColors.SubText)
                }
            }
            Divider()
            Text("Style", fontSize = 15.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconStyle.entries.forEach { st ->
                    val img = remember(st, a.iconColor, a.iconColor2) {
                        AppIcon.render(context, IconGlyph.Main, st, a.iconColor, a.iconColor2, 168).asImageBitmap()
                    }
                    val selected = st == a.iconStyle
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AppColors.Accent.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable { setIcon(context, app, a.copy(iconStyle = st)) }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(img, "Style ${st.name}", modifier = Modifier.size(56.dp).clip(CircleShape))
                        Text("${st.name} · ${st.label}", fontSize = 12.sp, color = if (selected) AppColors.Accent else AppColors.SubText, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable { pickIcon = 1 }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Main color", fontSize = 15.sp)
                    Text("Color wheel", fontSize = 12.sp, color = AppColors.SubText)
                }
                Swatch(Color(a.iconColor))
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable { pickIcon = 2 }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Second color", fontSize = 15.sp)
                    Text("Color wheel", fontSize = 12.sp, color = AppColors.SubText)
                }
                Swatch(Color(a.iconColor2))
            }
            Divider()
            Row1("Add icon to home screen", null, "Uses your exact colors. The app drawer uses the closest of 357 ready-made designs.") {
                if (!AppIcon.pinOrUpdateShortcut(context, IconGlyph.Main, a.iconStyle, a.iconColor, a.iconColor2, ask = true)) {
                    Toast.makeText(context, "Your home screen doesn't allow adding shortcuts", Toast.LENGTH_SHORT).show()
                }
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable {
                setIcon(context, app, a.copy(iconStyle = IconStyle.A, iconColor = AppIcon.DEFAULT_MAIN, iconColor2 = AppIcon.DEFAULT_SECOND))
            }.heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Reset to original icon", color = AppColors.AccentInk, fontSize = 15.sp)
            }
        }

        // ------------------------------------------------ 3. General
        if (group == "Look") Section("General") { Row1("Default tab on launch", a.startTab.label) { startDialog = true } }

        // ------------------------------------------------ Privacy
        if (group == "Privacy") Section("Screen") {
            var guard by remember { mutableStateOf(ScreenGuard.isOn(context)) }
            Row(Modifier.fillMaxWidth().clickable { guard = !guard; ScreenGuard.set(context, guard) }.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = guard, onCheckedChange = { guard = it; ScreenGuard.set(context, it) }, colors = CheckboxDefaults.colors(checkedColor = AppColors.Accent))
                Column(Modifier.weight(1f)) {
                    Text("Screen protection", fontSize = 15.sp)
                    Text("Blanks the app in the recent apps list and blocks screenshots and screen recording", fontSize = 12.sp, color = AppColors.SubText)
                }
            }
        }

        // ------------------------------------------------ 4. Calls
        if (group == "Calls") Section("Calls") {
            Row1("Call settings", null, "Unknown callers, decline with message, recording", onOpenCallSettings)
            Divider()
            Row1("Speed dial", null, "Hold a number on the dialpad to call", onOpenSpeedDial)
            Divider()
            Row1("Call check", null, "Recent calls, error codes, why a call was blocked") { callCheckDialog = true }
        }

        // ------------------------------------------------ 5. Chats
        if (group == "Chats") Section("Chats") {
            Row1("Pop-down banner", null, "Keep \"Pop on screen\" on for Messages so new texts drop down from the top") {
                val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, com.blackout.communications.chats.MessageNotifications.CHANNEL)
                runCatching { context.startActivity(intent) }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                }
            }
            Divider()
            Row1("Message check", null, "Is everything set so texts reach you?") { checkDialog = true }
        }

        // ------------------------------------------------ 6. Blocked numbers
        if (group == "Privacy") Section("Blocked numbers") { Row1("Blocked list", null, "Blocks both calls and texts", onOpenBlocked) }

        // ------------------------------------------------ 7. Backup
        if (group == "Backup") Section("Backup") {
            Row1("Backup folder", folderName ?: "Not chosen") { pickFolder.launch(null) }
            Divider()
            Row1(if (busy) "Working…" else "Back up now", null, "Encrypted with your passphrase (.cmbk)") {
                if (busy) return@Row1
                if (Backup.folder(context) == null) { pickFolder.launch(null); return@Row1 }
                exportDialog = true
            }
            Divider()
            Row1("Import from a backup file", null, "Adds only what's missing") { pickImport.launch(arrayOf("*/*")) }
            Divider()
            Text(
                (if (lastBackup > 0) "Last backup: " + SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(lastBackup)) else "No backup yet") +
                    ". You'll get a reminder every 2 weeks.",
                fontSize = 13.sp, color = AppColors.SubText, modifier = Modifier.padding(16.dp),
            )
        }

        // ------------------------------------------------ 8. About
        if (group == null) Section("About") {
            Row1("Open GitHub Releases", null, "Opens in your browser") { com.blackout.communications.Version.openReleases(context) }
            Divider()
            Text(com.blackout.communications.Version.full, fontSize = 15.sp, modifier = Modifier.padding(start = 16.dp, top = 14.dp))
            Text(
                "This app has no internet permission. No data leaves your phone.",
                fontSize = 14.sp, color = AppColors.SubText, modifier = Modifier.padding(16.dp),
            )
        }
        Spacer(Modifier.height(32.dp))
    }

    // ------------------------------------------------ Dialogs
    if (checkDialog) MessageCheckDialog { checkDialog = false }
    if (exportDialog) PassphraseDialog(
        title = "Encrypt this backup",
        text = "Choose a passphrase (at least ${Backup.MIN_PASSPHRASE} characters). You need it to restore. If you forget it, the backup cannot be opened.",
        confirm = "Back up",
        extraLabel = "Save without encryption",
        onExtra = { exportDialog = false; runExport(null) },
        onDone = { pass -> exportDialog = false; runExport(pass) },
        onCancel = { exportDialog = false },
        minLength = Backup.MIN_PASSPHRASE,
        askTwice = true,
    )
    importFile?.let { f ->
        PassphraseDialog(
            title = "Encrypted backup",
            text = importNote ?: "Type the passphrase you chose when you made this backup.",
            confirm = "Restore",
            extraLabel = null,
            onExtra = {},
            onDone = { pass -> runImport(f, pass) },
            onCancel = { importFile = null; importNote = null },
            minLength = 1,
            askTwice = false,
        )
    }
    if (callCheckDialog) CallCheckDialog { callCheckDialog = false }
    if (themeDialog) ChoiceDialog("Theme", ThemeMode.entries.map { it.label }, a.theme.ordinal, { themeDialog = false }) { i ->
        update { it.copy(theme = ThemeMode.entries[i]) }; themeDialog = false
    }
    if (sizeDialog) ChoiceDialog("Text size", TextSize.entries.map { it.label }, a.textSize.ordinal, { sizeDialog = false }) { i ->
        update { it.copy(textSize = TextSize.entries[i]) }; sizeDialog = false
    }
    if (startDialog) ChoiceDialog("Default tab on launch", StartTab.entries.map { it.label }, a.startTab.ordinal, { startDialog = false }) { i ->
        update { it.copy(startTab = StartTab.entries[i]) }; startDialog = false
    }
    pickSlot?.let { slot ->
        val current = (if (a.sameForAllTabs) a.palette else a.tabPalettes[editTab] ?: a.palette).colors[slot]
        fun set(argb: Int?) = update { cur ->
            if (cur.sameForAllTabs) cur.copy(palette = cur.palette.with(slot, argb))
            else cur.copy(tabPalettes = cur.tabPalettes + (editTab to (cur.tabPalettes[editTab] ?: cur.palette).with(slot, argb)))
        }
        ColorPickerDialog(
            title = slot.label,
            initial = current ?: themeColor(slot).toArgbInt(),
            onPick = { set(it); pickSlot = null },
            onDismiss = { pickSlot = null },
            resetLabel = "Use theme color",
            onReset = { set(null); pickSlot = null },
        )
    }
    if (pickIcon != 0) {
        val main = pickIcon == 1
        ColorPickerDialog(
            title = if (main) "Icon main color" else "Icon second color",
            initial = if (main) a.iconColor else a.iconColor2,
            onPick = { color ->
                pickIcon = 0
                setIcon(context, app, if (main) a.copy(iconColor = color) else a.copy(iconColor2 = color))
                Toast.makeText(context, "Icon updated. Your home screen may take a moment to refresh.", Toast.LENGTH_LONG).show()
            },
            onDismiss = { pickIcon = 0 },
            resetLabel = "Original",
            onReset = {
                pickIcon = 0
                setIcon(context, app, if (main) a.copy(iconColor = AppIcon.DEFAULT_MAIN) else a.copy(iconColor2 = AppIcon.DEFAULT_SECOND))
            },
        )
    }
}

/** Saves the icon choice and updates the app drawer icon and home-screen shortcut. */
private fun setIcon(context: android.content.Context, app: CommunicationsApp, next: Appearance) {
    app.updateAppearance { it.copy(iconStyle = next.iconStyle, iconColor = next.iconColor, iconColor2 = next.iconColor2) }
    AppIcon.applyDrawerIcons(context, next.iconStyle, next.iconColor, next.iconColor2)
    AppIcon.updatePinnedShortcuts(context, next.iconStyle, next.iconColor, next.iconColor2)
}

private fun themeColor(slot: ColorSlot): Color = when (slot) {
    ColorSlot.Accent -> AppColors.Accent
    ColorSlot.Background -> AppColors.Background
    ColorSlot.Text -> AppColors.Text
    ColorSlot.MyBubble -> AppColors.MyBubble
    ColorSlot.TheirBubble -> AppColors.TheirBubble
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

/** The five Settings groups and what each holds. */
internal val SettingsGroups = listOf(
    "Look" to "Theme, colors, pictures, text size, app icon, start tab",
    "Calls" to "Call settings, speed dial, call check",
    "Chats" to "Pop-down banner, message check",
    "Privacy" to "Screen protection, blocked numbers",
    "Backup" to "Backup folder, back up now, import, reminder",
)

@Composable
private fun GroupRow(name: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open $name", onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(summary, fontSize = 13.sp, color = AppColors.SubText)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = AppColors.SubText)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), color = AppColors.SubText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp))
    InfoCard { content() }
}

@Composable
private fun Divider() = HorizontalDivider(color = AppColors.Line)

@Composable
private fun Row1(label: String, value: String?, sub: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = AppColors.SubText)
        }
        if (value != null) Text(value, fontSize = 14.sp, color = AppColors.SubText)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AppColors.SubText)
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange, colors = CheckboxDefaults.colors(checkedColor = AppColors.Accent))
        Text(label, fontSize = 15.sp)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = AppColors.Accent))
        Text(label, fontSize = 14.sp)
    }
}

@Composable
private fun SmallChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        color = if (selected) AppColors.onColor(AppColors.Accent) else AppColors.Text,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (selected) AppColors.Accent else AppColors.Background)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { i, o ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(i) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = i == selected, onClick = { onPick(i) }, colors = RadioButtonDefaults.colors(selectedColor = AppColors.Accent))
                        Text(o, fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}


/** Asks for a passphrase. The text is handed back as a CharArray the caller wipes after use. */
@androidx.compose.runtime.Composable
private fun PassphraseDialog(
    title: String,
    text: String,
    confirm: String,
    extraLabel: String?,
    onExtra: () -> Unit,
    onDone: (CharArray) -> Unit,
    onCancel: () -> Unit,
    minLength: Int,
    askTwice: Boolean,
) {
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    val ok = one.length >= minLength && (!askTwice || one == two)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column {
                Text(text, fontSize = 14.sp)
                androidx.compose.material3.OutlinedTextField(
                    value = one, onValueChange = { one = it }, singleLine = true, label = { Text("Passphrase") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                )
                if (askTwice) androidx.compose.material3.OutlinedTextField(
                    value = two, onValueChange = { two = it }, singleLine = true, label = { Text("Type it again") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                )
                if (extraLabel != null) TextButton(onClick = onExtra) { Text(extraLabel) }
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onDone(one.toCharArray()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
