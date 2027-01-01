package com.stacq.ptu.data

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.stacq.ptu.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Also enforced by firestore.rules, which is what actually protects the data. */
const val COLLEGE = "ptuniv.edu.in"

fun isCollegeMail(mail: String?): Boolean {
    val parts = mail.orEmpty().trim().lowercase().split("@")
    return parts.size == 2 && parts[0].isNotEmpty() && parts[1] == COLLEGE
}

/** A message written for the student who will read it. */
open class Problem(message: String) : Exception(message)

/** Firebase keeps the session on the phone and renews its token by itself. */
class Auth(private val firebase: FirebaseAuth = FirebaseAuth.getInstance()) {
    val user: FirebaseUser? get() = firebase.currentUser?.takeIf { isCollegeMail(it.email) }

    /** False when the student closed Google's sheet. */
    suspend fun google(activity: Context): Boolean = explain {
        val option = GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id))
            .setHostedDomainFilter(COLLEGE)
            .build()
        val credential = try {
            CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build()).credential
        } catch (_: GetCredentialCancellationException) {
            return@explain false
        }
        val token = GoogleIdTokenCredential.createFrom(credential.data)
        // The account id is a mail address, so strangers are turned away
        // before an account is made for them.
        if (!isCollegeMail(token.id)) {
            forgetChoice(activity)
            throw Problem("${token.id} is not a college account. Choose your @$COLLEGE one.")
        }
        firebase.signInWithCredential(GoogleAuthProvider.getCredential(token.idToken, null)).await()
        true
    }

    suspend fun signIn(mail: String, password: String) = explain {
        requireCollege(mail)
        firebase.signInWithEmailAndPassword(mail.trim(), password).await()
        if (user?.isEmailVerified == false) sendLink()
    }

    suspend fun create(mail: String, password: String) = explain {
        requireCollege(mail)
        if (password.length < 8) throw Problem("Use at least 8 characters for the password.")
        firebase.createUserWithEmailAndPassword(mail.trim(), password).await()
        sendLink()
    }

    suspend fun sendLink() = explain { firebase.currentUser?.sendEmailVerification()?.await(); Unit }

    suspend fun resetPassword(mail: String) = explain {
        requireCollege(mail)
        firebase.sendPasswordResetEmail(mail.trim()).await()
        Unit
    }

    /** Asks Firebase whether the link was opened, and refreshes the token that says so. */
    suspend fun checkVerified(): Boolean = explain {
        val u = firebase.currentUser ?: return@explain false
        u.reload().await()
        val ok = firebase.currentUser?.isEmailVerified == true
        if (ok) firebase.currentUser?.getIdToken(true)?.await()
        ok
    }

    /** The name others see. The sign-in is renewed so the rules know it too. */
    suspend fun rename(name: String) = explain {
        val u = firebase.currentUser ?: throw Problem("You are signed out. Sign in and try again.")
        u.updateProfile(com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
        u.getIdToken(true).await()
        Unit
    }

    /** Where the profile picture is, kept with the account so other phones find it too. */
    suspend fun picture(at: String?) = explain {
        val u = firebase.currentUser ?: throw Problem("You are signed out. Sign in and try again.")
        u.updateProfile(com.google.firebase.auth.UserProfileChangeRequest.Builder().setPhotoUri(at?.let(android.net.Uri::parse)).build()).await()
        Unit
    }

    suspend fun delete() = explain { firebase.currentUser?.delete()?.await(); Unit }

    fun signOut() = firebase.signOut()

    /** So Google asks which account to use next time. */
    suspend fun forgetChoice(context: Context) {
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Only affects which account Google suggests next time.
        }
    }

    private fun requireCollege(mail: String) {
        if (!isCollegeMail(mail)) throw Problem("Use your college mail, ending in @$COLLEGE.")
    }

    private suspend fun <T> explain(run: suspend () -> T): T = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Problem) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("Stacq", "auth: ${e.javaClass.simpleName}: ${e.message}")
        throw Problem(
            when (e) {
                is FirebaseNetworkException -> "No internet connection. Connect and try again."
                is FirebaseTooManyRequestsException -> "Too many tries. Wait a few minutes and try again."
                is FirebaseAuthWeakPasswordException -> "Choose a stronger password."
                is FirebaseAuthUserCollisionException -> "That mail already has an account. Sign in instead."
                is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException -> "That mail and password do not match."
                is NoCredentialException -> "No Google account found. Add your college account in the phone's settings, or use email."
                is GetCredentialException -> "Google sign-in is not available right now. Try again, or use email."
                else -> "That did not work. Try again."
            }
        )
    }
}
