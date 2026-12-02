package com.ngstudio.lumosort.data

import android.app.Activity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Google Play in-app updates.
 *
 * Normal updates are *flexible*: they download in the background while the player keeps playing, then
 * [readyToInstall] turns on and the home screen offers "Restart to update". An update you publish with
 * in-app update priority 4–5 (Play Console / Publishing API), or one that has been waiting for 7+ days, is
 * *immediate*: Play shows its full-screen update flow.
 * Only works for installs that came from Google Play (internal testing track is fine); sideloaded builds see no update.
 */
object InAppUpdate {
    /** A flexible update has finished downloading and needs a restart. */
    var readyToInstall by mutableStateOf(false); private set

    private var manager: AppUpdateManager? = null
    /** Flexible prompt is shown at most once per app session (the player may have said "not now"). */
    private var askedFlexible = false
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private val listener = InstallStateUpdatedListener { s ->
        if (s.installStatus() == InstallStatus.DOWNLOADED) readyToInstall = true
    }

    fun attach(activity: Activity, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        this.launcher = launcher
        manager = AppUpdateManagerFactory.create(activity).also { it.registerListener(listener) }
    }

    fun detach() {
        manager?.unregisterListener(listener)
        manager = null; launcher = null
    }

    /** Called on app start and on every resume. */
    fun check() {
        val m = manager ?: return
        val l = launcher ?: return
        m.appUpdateInfo.addOnSuccessListener { info ->
            when {
                // finished downloading while we were away
                info.installStatus() == InstallStatus.DOWNLOADED -> readyToInstall = true
                // an immediate update that was interrupted: resume it
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                    runCatching { m.startUpdateFlowForResult(info, l, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()) }
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE -> {
                    val urgent = info.updatePriority() >= 4 || (info.clientVersionStalenessDays() ?: 0) >= 7
                    val type = if (urgent && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) AppUpdateType.IMMEDIATE
                        else if (!askedFlexible && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) AppUpdateType.FLEXIBLE else return@addOnSuccessListener
                    if (type == AppUpdateType.FLEXIBLE) askedFlexible = true
                    runCatching { m.startUpdateFlowForResult(info, l, AppUpdateOptions.newBuilder(type).build()) }
                }
            }
        }
    }

    /** Installs a downloaded flexible update (the app restarts). */
    fun install() { manager?.completeUpdate() }
}
