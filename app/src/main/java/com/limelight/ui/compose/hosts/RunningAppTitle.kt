package com.limelight.ui.compose.hosts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.nvstream.http.NvHTTP
import com.limelight.utils.CacheHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Reader

/** Reuse the host's app list without polling the host or parsing XML on the UI thread. */
@Composable
internal fun runningAppTitle(host: HostRuntimeSnapshot, appId: Int): String? {
    val context = LocalContext.current.applicationContext
    val id = host.record.identity.id.value
    val xml = host.rawAppList
    // Drop the previous value immediately when the host, app, or list changes.
    return key(id, appId, xml) {
        val name by produceState<String?>(null) {
            value = withContext(Dispatchers.IO) {
                try {
                    if (xml != null) {
                        xml.reader().use { findTitle(it, appId) }
                    } else if (id != "." && id != ".." && '/' !in id && '\\' !in id) {
                        CacheHelper.openCacheFileForInput(context.cacheDir, "applist", id)
                            .bufferedReader().use { findTitle(it, appId) }
                    } else null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The cache can be absent, malformed, or in the middle of a write.
                    null
                }
            }
        }
        name
    }
}

private fun findTitle(reader: Reader, appId: Int): String? =
    NvHTTP.getAppListByReader(reader).firstOrNull { it.appId == appId }?.appName
        ?.trim()?.takeIf { it.isNotEmpty() }
