package com.stacq.ptu

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/** Turn on with: adb shell setprop debug.stacq.local 1. Runs after Firebase starts, before any screen. */
class LocalFirebase : ContentProvider() {
    override fun onCreate(): Boolean {
        val on = Runtime.getRuntime().exec(arrayOf("getprop", "debug.stacq.local")).inputStream.bufferedReader().readText().trim() == "1"
        if (on) {
            FirebaseAuth.getInstance().useEmulator("10.0.2.2", 9099)
            FirebaseFirestore.getInstance().useEmulator("10.0.2.2", 8080)
            com.stacq.ptu.data.Web.base = "http://10.0.2.2:8080/v1"
            com.stacq.ptu.data.Files.base = "http://10.0.2.2:8787"
        }
        return true
    }

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
}
