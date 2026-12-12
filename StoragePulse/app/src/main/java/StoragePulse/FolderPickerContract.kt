package com.astrome.storagepulse

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContract

private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

/** Common folders offered as one-tap chips. */
enum class QuickFolder(val label: String) {
    DOWNLOAD("Download"),
    DCIM("DCIM"),
    PICTURES("Pictures"),
    WHATSAPP("WhatsApp");

    /** Document id on the primary storage volume. */
    val documentId: String
        get() = when (this) {
            DOWNLOAD -> "primary:Download"
            DCIM -> "primary:DCIM"
            PICTURES -> "primary:Pictures"
            WHATSAPP ->
                if (Build.VERSION.SDK_INT >= 30) "primary:Android/media/com.whatsapp/WhatsApp"
                else "primary:WhatsApp"
        }

    /** Where the system folder picker should open, so the user only has to confirm. */
    fun initialUri(): Uri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, documentId)
}

/** True when [treeUri] is a granted tree for exactly this quick folder. */
fun isQuickFolderGranted(treeUri: String, quick: QuickFolder): Boolean = try {
    DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)) == quick.documentId
} catch (e: Exception) {
    false
}

/**
 * Opens the system folder picker (Storage Access Framework), optionally pre-navigated to a folder.
 * Input: initial location or null; output: the granted tree URI or null if cancelled.
 */
class OpenFolderWithHint : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        if (input != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, input)
        }
        return intent
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}
