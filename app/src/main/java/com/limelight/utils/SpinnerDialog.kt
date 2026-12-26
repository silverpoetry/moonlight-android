package com.limelight.utils

import android.app.Activity
import android.content.DialogInterface
import android.graphics.Color
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toDrawable
import com.limelight.ui.compose.components.MoonlightDialogSurface
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Activity-owned progress dialog retaining the existing cancellation contract. */
class SpinnerDialog private constructor(
    private val activity: Activity,
    private val title: String,
    initialMessage: String,
    private val finish: Boolean,
) : Runnable, DialogInterface.OnCancelListener {
    private var progress: android.app.Dialog? = null
    private var messageText by mutableStateOf(initialMessage)
    private var cancelEnabled by mutableStateOf(finish)
    private var cancelCallback by mutableStateOf<Runnable?>(null)
    private var closed = false

    fun dismiss() {
        activity.runOnUiThread {
            if (closed) return@runOnUiThread
            closed = true
            val dialog = progress
            progress = null
            cancelCallback = null
            synchronized(rundownDialogs) { rundownDialogs.remove(this) }
            dialog?.takeIf { it.isShowing }?.dismiss()
        }
    }

    fun setCancelAction(action: Runnable?) {
        activity.runOnUiThread {
            if (!closed) cancelCallback = action
        }
    }

    fun setMessage(message: String) {
        activity.runOnUiThread { this.messageText = message }
    }

    fun setFinishOnCancelEnabled(enabled: Boolean) {
        activity.runOnUiThread {
            cancelEnabled = enabled
            progress?.let { dialog ->
                if (finish) {
                    dialog.setCancelable(enabled)
                    dialog.setCanceledOnTouchOutside(false)
                }
            }
        }
    }

    override fun run() {
        if (closed || progress != null || activity.isFinishing || activity.isDestroyed) return

        val dialog = ComponentDialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setOnCancelListener(this)
        dialog.setCancelable(finish && cancelEnabled)
        dialog.setCanceledOnTouchOutside(false)
        val content = ComposeView(activity).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow,
            )
            setContent {
                MoonlightThemeFromSettings {
                    MoonlightDialogSurface(maxWidth = 480.dp) {
                        if (useMiuix) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary, size = 36.dp)
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MiText(title, style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center)
                                    MiText(messageText, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                if (cancelCallback != null && cancelEnabled) {
                                    GlassDialogButton(onClick = dialog::cancel, modifier = Modifier.fillMaxWidth()) {
                                        MiText(activity.getString(android.R.string.cancel))
                                    }
                                }
                            }
                        } else Row(
                            modifier = Modifier.padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            CircularProgressIndicator()
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = messageText,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (cancelCallback != null && cancelEnabled) {
                                TextButton(onClick = { dialog.cancel() }) {
                                    Text(activity.getString(android.R.string.cancel))
                                }
                            }
                        }
                    }
                }
            }
        }
        progress = dialog
        dialog.setContentView(content)
        synchronized(rundownDialogs) { rundownDialogs.add(this) }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.35f)
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    override fun onCancel(dialog: DialogInterface) {
        if (closed || progress !== dialog) return
        closed = true
        val action = cancelCallback
        cancelCallback = null
        synchronized(rundownDialogs) { rundownDialogs.remove(this) }
        progress = null
        if (finish && cancelEnabled) {
            if (action != null) action.run() else activity.finish()
        }
    }

    companion object {
        private val rundownDialogs = ArrayList<SpinnerDialog>()

        @JvmStatic
        fun displayDialog(
            activity: Activity,
            title: String,
            message: String,
            finish: Boolean,
        ): SpinnerDialog = SpinnerDialog(activity, title, message, finish).also {
            activity.runOnUiThread(it)
        }

        @JvmStatic
        fun closeDialogs(activity: Activity) {
            val matches = synchronized(rundownDialogs) {
                rundownDialogs.filter { it.activity === activity }.also {
                    rundownDialogs.removeAll(it.toSet())
                }
            }
            matches.forEach { it.dismiss() }
        }
    }
}
