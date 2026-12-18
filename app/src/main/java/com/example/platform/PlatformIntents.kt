package com.example.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * Zero-permission Android system intents for dialing, inserting contacts, copying, and sharing files.
 */
object PlatformIntents {

    fun dialOrCopyPhone(context: Context, phone: String): Boolean {
        val clean = phone.trim()
        if (clean.isBlank()) return false
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(dialIntent)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            copyToClipboard(context, "Phone", clean)
            Toast.makeText(context, "No dialer found. Copied $clean", Toast.LENGTH_SHORT).show()
            false
        } catch (_: Exception) {
            copyToClipboard(context, "Phone", clean)
            Toast.makeText(context, "Could not open dialer. Copied $clean", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun savePersonToPhoneContacts(context: Context, name: String, phone: String, town: String) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.NAME, name)
            if (phone.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.PHONE, phone)
            }
            if (town.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.POSTAL, town)
            }
        }
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "No Contacts app available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, title)
        runCatching { context.startActivity(chooser) }.onFailure {
            Toast.makeText(context, "Saved at ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyUriToPrivateMedia(context: Context, uri: Uri, fileNamePrefix: String): String? {
        return runCatching {
            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val dest = File(dir, "${fileNamePrefix}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.absolutePath
        }.getOrNull()
    }

    fun extractPickedContact(context: Context, contactUri: Uri): Pair<String, String>? {
        return runCatching {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(contactUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0).orEmpty()
                    val number = cursor.getString(1).orEmpty()
                    name to number
                } else null
            }
        }.getOrNull()
    }
}
