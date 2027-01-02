package com.stacq.ptu

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Problem
import com.stacq.ptu.glass.LocalFrost
import com.stacq.ptu.screens.Home
import com.stacq.ptu.screens.Onboarding
import com.stacq.ptu.ui.StacqTheme
import com.stacq.ptu.ui.Theme

class MainActivity : ComponentActivity() {
    private companion object {
        /** Outlives a rotation, so an upload is not cut off by one. */
        var kept: StacqState? = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** Links to a paper, and files shared into Stacq from WhatsApp, Files or any other app. */
    private fun take(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            // Anybody can write such a link, so nothing but the id of a paper is taken from it.
            intent.data?.let { Regex("^/?(?:p/)?([A-Za-z0-9]{20})/?$").find(it.path.orEmpty())?.groupValues?.get(1) }?.let { kept?.link = it }
            return
        }
        val all = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        // Only what another app really gives away: never a path, which could point at this app's own files.
        kept?.incoming = all.filter { it.scheme == "content" && it.authority?.startsWith(packageName) == false }.take(40)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = kept ?: StacqState(applicationContext.getSharedPreferences("stacq", MODE_PRIVATE), Files(applicationContext)).also { kept = it }
        // A rotation and the list of recent apps bring the same intent again.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) take(intent)
        setContent {
            val dark = when (state.look) {
                Look.System -> isSystemInDarkTheme()
                Look.Light -> false
                Look.Dark -> true
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            // A returning student gets in at once; this catches up in the background.
            LaunchedEffect(Unit) {
                if (state.gate == Gate.Ready) try {
                    state.refresh()
                } catch (_: Problem) {
                    // Offline: the copy on the phone is good enough.
                }
            }
            var opened by rememberSaveable { mutableStateOf(false) }
            StacqTheme(dark) {
                CompositionLocalProvider(LocalFrost provides state.frost) {
                    AnimatedContent(
                        opened && state.gate == Gate.Ready,
                        Modifier.fillMaxSize().background(Theme.colors.bg),
                        transitionSpec = {
                            // Home pops forward as the glass opens past the viewer.
                            if (targetState) (fadeIn(tween(260, 60)) + scaleIn(spring(0.74f, 190f), 0.82f)) togetherWith
                                (fadeOut(tween(260)) + scaleOut(spring(1f, 160f), 1.25f))
                            else (fadeIn(tween(320)) + scaleIn(spring(1f, 200f), 1.06f)) togetherWith (fadeOut(tween(220)) + scaleOut(spring(1f, 200f), 0.9f))
                        },
                        label = "root",
                    ) { home ->
                        if (home) Home(state)
                        else Onboarding(state, skipSplash = opened, onOpened = { opened = true })
                    }
                }
            }
        }
    }
}
