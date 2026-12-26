package com.limelight.ui.compose.components

import android.app.Activity
import android.app.Dialog
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.limelight.BaseActivity
import com.limelight.settings.android.InterfaceStyleStore
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One dismissal contract for an activity window and an in-page Miuix overlay. */
class PageModal internal constructor(private val window: Dialog? = null) {
    internal var visible by mutableStateOf(true)
        private set
    private var mounted = false
    private var completed = false
    private var listener: Runnable? = null
    internal var release: (() -> Unit)? = null

    init { window?.setOnDismissListener { finish() } }

    fun setOnDismissListener(action: Runnable?) { listener = action }
    fun isShowing() = !completed && (window?.isShowing ?: visible)
    internal fun mounted() { mounted = true }

    fun dismiss() {
        if (completed || !visible) return
        visible = false
        if (window != null) window.dismiss()
        else if (!mounted) finish()
    }

    internal fun finish() {
        if (completed) return
        completed = true
        visible = false
        release?.invoke()
        release = null
        listener?.run()
        listener = null
    }
}

/** Hosted beside, never inside, the captured content. Tied to one activity, no process globals. */
class PageOverlays {
    private class Entry(
        val modal: PageModal,
        val render: @Composable (PageModal, LayerBackdrop?) -> Unit,
    )

    private var current by mutableStateOf<Entry?>(null)
    private var attached = false

    internal fun present(render: @Composable (PageModal, LayerBackdrop?) -> Unit): PageModal {
        clear()
        val modal = PageModal()
        modal.release = { if (current?.modal === modal) current = null }
        current = Entry(modal, render)
        return modal
    }

    fun clear() { current?.modal?.finish() }

    @Composable
    internal fun Host(blur: Boolean, content: @Composable () -> Unit) {
        DisposableEffect(this) {
            attached = true
            onDispose { attached = false; clear() }
        }
        val entry = current
        val backdrop = rememberPageBackdrop(blur && entry != null)
        Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            content()
        }
        if (entry != null) key(entry.modal) {
            entry.render(entry.modal, backdrop)
            SideEffect { entry.modal.mounted() }
        }
    }

    companion object {
        internal fun forPage(context: Context): PageOverlays? =
            (context as? BaseActivity)?.pageOverlays?.takeIf {
                it.attached && InterfaceStyleStore(context).current.miuix
            }

        @JvmStatic
        fun confirm(activity: Activity, title: String, message: String, confirm: String,
                    onYes: Runnable?, onNo: Runnable?): Boolean {
            val host = forPage(activity) ?: return false
            host.present { modal, backdrop ->
                GlassDialog(
                    show = modal.visible, backdrop = backdrop, title = title.trim(),
                    onDismissRequest = modal::dismiss, onDismissFinished = modal::finish,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text(message.trim(), style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        MiDialogButtons(
                            onCancel = { if (modal.isShowing()) { modal.dismiss(); onNo?.run() } },
                            onConfirm = { if (modal.isShowing()) { modal.dismiss(); onYes?.run() } },
                            confirmText = confirm.trim(), destructive = true,
                        )
                    }
                }
            }
            return true
        }
    }
}
