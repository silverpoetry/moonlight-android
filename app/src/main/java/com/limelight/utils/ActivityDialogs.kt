package com.limelight.utils

import android.app.Activity
import androidx.core.view.doOnDetach
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.limelight.R

/** Dialogs live on their owner's window. All access is confined to its UI thread. */
internal class ActivityDialogs private constructor(private val owner: Activity) {
    val messages = mutableSetOf<Dialog>()
    val progress = mutableSetOf<SpinnerDialog>()

    companion object {
        fun existing(activity: Activity): ActivityDialogs? =
            (activity.window.peekDecorView()?.getTag(R.id.activity_dialogs) as? ActivityDialogs)
                ?.takeIf { it.owner === activity }

        fun of(activity: Activity): ActivityDialogs {
            existing(activity)?.let { return it }
            val decor = activity.window.decorView
            val dialogs = ActivityDialogs(activity)
            decor.setTag(R.id.activity_dialogs, dialogs)
            // Android can preserve the decor view across recreation. Close the old
            // owner's windows before its replacement can attach to that decor.
            fun release() {
                if (decor.getTag(R.id.activity_dialogs) !== dialogs) return
                Dialog.closeDialogs(activity)
                SpinnerDialog.closeDialogs(activity)
                decor.setTag(R.id.activity_dialogs, null)
            }
            if (activity is LifecycleOwner) {
                activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                    override fun onDestroy(owner: LifecycleOwner) = release()
                })
            } else {
                decor.doOnDetach { release() }
            }
            return dialogs
        }
    }
}

/** A removed window can still report isShowing until Android dispatches dismissal. */
internal fun android.app.Dialog.dismissIfOwned() {
    if (isShowing && window?.peekDecorView()?.parent != null) dismiss()
}
