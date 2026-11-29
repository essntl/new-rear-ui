package dev.kb896.aiusage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.kb896.aiusage.widget.LayoutHistory
import dev.kb896.aiusage.widget.NormRect
import dev.kb896.aiusage.widget.WidgetInstance
import dev.kb896.aiusage.widget.WidgetMigration
import dev.kb896.aiusage.widget.WidgetPage
import dev.kb896.aiusage.widget.WidgetRegistry
import dev.kb896.aiusage.widget.WidgetSettings
import dev.kb896.aiusage.widget.WidgetsConfig
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * THE LAYOUT EDITOR (Clock tab → Widgets & layout): the back's live preview with its widgets
 * to drag, resize and pinch (LayoutEditorView), one page at a time, and under it the picked
 * widget's own settings, generated from its schema like every other widget card.
 *
 * Every change is saved as it is made — the back moves with the finger's lift — and kept in
 * a history for Undo. Reset puts the page's widgets back where they start; it is undoable too.
 */
@Composable
internal fun LayoutEditorDialog(activity: MainActivity, onDismiss: () -> Unit) {
    val config = activity.uiConfigState.value
    val history = remember { LayoutHistory(config.widgetsResolved) }
    var canUndo by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(WidgetPage.CLOCK) }
    var selected by remember { mutableStateOf<String?>(null) }
    var editorRef by remember { mutableStateOf<LayoutEditorView?>(null) }

    fun save(next: WidgetsConfig) {
        history.commit(next)
        canUndo = history.canUndo
        activity.writeConfig { it.copy(widgets = next) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Widgets & layout",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MiuixButton(text = "Done", onClick = onDismiss, primary = true)
            }
            MiuixPillsRow(
                label = "Page",
                options = listOf("Clock", "Music"),
                selectedIndex = if (page == WidgetPage.CLOCK) 0 else 1,
                onSelect = { i -> page = if (i == 0) WidgetPage.CLOCK else WidgetPage.MEDIA; selected = null },
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(18.dp)),
                factory = { ctx ->
                    LayoutEditorView(ctx).also { v ->
                        editorRef = v
                        v.onSelect = { uid -> selected = uid }
                        v.onCommit = { next -> save(next) }
                    }
                },
                update = { v ->
                    v.config = activity.uiConfigState.value
                    if (v.page != page) v.page = page
                },
            )
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    val addable = WidgetRegistry.addable(page)
                    MiuixButton(
                        text = "Add widget",
                        enabled = addable.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activity.openChoicePicker("Add a widget", addable.map { it.displayName }, -1) { i ->
                                val w = addable[i]
                                val now = activity.uiConfigState.value.widgetsResolved
                                val uid = WidgetMigration.newUid(w.id, now.instances.map { it.uid })
                                val inst = WidgetInstance(uid, w.id, page, frame = NormRect.centred(w.sizes.first()))
                                save(now.copy(instances = now.instances + inst))
                                editorRef?.select(uid)
                                // A clock widget takes the clock page's middle: the panel's own clock
                                // stands aside rather than the two being drawn over each other.
                                if (w.id.startsWith("clock.") && page == WidgetPage.CLOCK && activity.uiConfigState.value.infoClockOn) {
                                    activity.writeConfig { it.copy(infoClock = false) }
                                    android.widget.Toast.makeText(activity, "The panel's own clock is hidden. Turn it back on under Clock face.", android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                    )
                    MiuixButton(
                        text = "Undo",
                        enabled = canUndo,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            history.undo()?.let { prev ->
                                canUndo = history.canUndo
                                activity.writeConfig { it.copy(widgets = prev) }
                            }
                        },
                    )
                    MiuixButton(
                        text = "Reset",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val now = activity.uiConfigState.value.widgetsResolved
                            save(now.copy(instances = now.instances.map { if (it.page == page) it.copy(frame = null) else it }))
                        },
                    )
                }
                val current = activity.uiConfigState.value.widgetsResolved
                val inst = selected?.let { uid -> current.instances.firstOrNull { it.uid == uid } }
                val spec = inst?.let { WidgetRegistry.spec(it.type) }
                if (inst != null && spec != null) {
                    MiuixSectionCard(title = spec.displayName) {
                        WidgetOptionRows(activity, WidgetSettings(inst.settings, spec.options)) { key, raw ->
                            val now = activity.uiConfigState.value.widgetsResolved
                            save(now.withInstance(inst.uid) { i -> i.copy(settings = if (raw == null) i.settings - key else i.settings + (key to raw)) })
                        }
                        MiuixArrowRow("Remove widget") {
                            val now = activity.uiConfigState.value.widgetsResolved
                            save(now.copy(instances = now.instances.filter { it.uid != inst.uid }))
                            editorRef?.select(null)
                        }
                    }
                } else {
                    Text(
                        text = if (WidgetRegistry.addable(page).isEmpty()) "No widgets for this page yet."
                        else "Tap a widget to pick it, drag to move it, pull a corner or pinch to resize. It snaps to the edges, the centre lines and other widgets. The clock, weather and music built-ins stay where the panel puts them.",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}
