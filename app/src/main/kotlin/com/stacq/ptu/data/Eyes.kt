package com.stacq.ptu.data

import android.util.Log
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.firebase.FirebaseApp
import com.google.mlkit.vision.text.TextRecognition
import com.stacq.ptu.BuildConfig
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What reads the text of papers. Google Play services keeps it for all apps, so this one stays small;
 * a phone that lacks it fetches it once. Reading then happens on the phone, without internet.
 */
object Eyes {
    private val one = Mutex()
    private var there = BuildConfig.DEBUG

    /** True once papers can be read. Waits for that no longer than [most] milliseconds. */
    suspend fun open(most: Long): Boolean {
        if (!there) withTimeoutOrNull(most) { one.withLock { if (!there) there = fetch() } }
        return there
    }

    private suspend fun fetch(): Boolean {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val installer = ModuleInstall.getClient(FirebaseApp.getInstance().applicationContext)
        val done = CompletableDeferred<Boolean>()
        val listener = InstallStatusListener {
            if (it.installState == InstallState.STATE_COMPLETED) done.complete(true)
            else if (it.installState == InstallState.STATE_FAILED || it.installState == InstallState.STATE_CANCELED) done.complete(false)
        }
        return try {
            installer.areModulesAvailable(reader).await().areModulesAvailable() ||
                installer.installModules(ModuleInstallRequest.newBuilder().addApi(reader).setListener(listener).build()).await().areModulesAlreadyInstalled() || done.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Stacq", "eyes: ${e.javaClass.simpleName}: ${e.message}")
            false
        } finally {
            installer.unregisterListener(listener)
            reader.close()
        }
    }
}
