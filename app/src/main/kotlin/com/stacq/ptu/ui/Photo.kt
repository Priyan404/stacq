package com.stacq.ptu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Problem

/** The student's picture, kept on the phone after the first load. */
@Composable
fun rememberPhoto(url: String?, files: Files): State<ImageBitmap?> = produceState<ImageBitmap?>(null, url) {
    value = try {
        url?.let { files.face(it) }?.asImageBitmap()
    } catch (_: Problem) {
        null
    }
}
