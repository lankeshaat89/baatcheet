package com.example.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppUpdateConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Copies the latest installed universal app APK into a private FileProvider cache folder
 * using a versioned filename (atomic write + stale cleanup) and shares it via Android's
 * native Share sheet without requesting any storage permissions.
 * When a newer remote release is published in appConfig/version, referrals automatically
 * include its direct download link so recipients always receive all latest features.
 */
object AppApkShareHelper {

    fun getCurrentVersionLabel(): String = "v${BuildConfig.VERSION_NAME}"

    fun getShareableFileName(): String =
        "BaatCheet-v${BuildConfig.VERSION_NAME}-b${BuildConfig.VERSION_CODE}.apk"

    fun isRemoteUpdateNewer(updateConfig: AppUpdateConfig?): Boolean {
        return updateConfig != null &&
            updateConfig.latestVersionCode > BuildConfig.VERSION_CODE &&
            updateConfig.downloadUrl.isNotBlank()
    }

    fun getInstalledApkSizeBytes(context: Context): Long {
        return try {
            val sourcePath = context.applicationInfo.publicSourceDir
                ?.takeIf { it.isNotBlank() }
                ?: context.applicationInfo.sourceDir
            val file = File(sourcePath)
            if (file.exists()) file.length() else 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun prepareShareableApk(context: Context): File? {
        return try {
            val sourcePath = context.applicationInfo.publicSourceDir
                ?.takeIf { it.isNotBlank() }
                ?: context.applicationInfo.sourceDir
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || sourceFile.length() <= 0L) return null

            val dir = File(context.cacheDir, "shared_apk")
            if (!dir.exists()) dir.mkdirs()

            val fileName = getShareableFileName()
            val targetFile = File(dir, fileName)
            val tempFile = File(dir, "$fileName.tmp")

            // Remove any older cached APKs or leftover temp files so recipients always get this exact build
            dir.listFiles()?.forEach { child ->
                if (child.name != fileName) {
                    try { child.delete() } catch (_: Exception) {}
                }
            }

            // Always overwrite from current installed source APK atomically to prevent stale/corrupt shares
            sourceFile.inputStream().use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                }
            }

            if (tempFile.length() != sourceFile.length() || tempFile.length() <= 0L) {
                try { tempFile.delete() } catch (_: Exception) {}
                return null
            }

            if (targetFile.exists()) {
                try { targetFile.delete() } catch (_: Exception) {}
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                try { tempFile.delete() } catch (_: Exception) {}
            }

            if (targetFile.exists() && targetFile.length() == sourceFile.length()) targetFile else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun shareApk(
        context: Context,
        username: String,
        updateConfig: AppUpdateConfig? = null
    ) {
        val hasSplits = !context.applicationInfo.splitSourceDirs.isNullOrEmpty()
        val apkFile = withContext(Dispatchers.IO) { prepareShareableApk(context) }
        if (apkFile == null) {
            Toast.makeText(
                context,
                context.getString(R.string.share_apk_error),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (hasSplits) {
            Toast.makeText(
                context,
                "Note: Export universal APK from build menu if install fails on split-APK devices.",
                Toast.LENGTH_LONG
            ).show()
        }

        try {
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
            val inviteText = buildInviteMessage(context, username, updateConfig)
            val displayName = getShareableFileName()

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, "BaatCheet ${getCurrentVersionLabel()}")
                putExtra(Intent.EXTRA_TEXT, inviteText)
                clipData = ClipData.newRawUri(displayName, apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, context.getString(R.string.share_apk_chooser_title))
                .apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.share_apk_error),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun shareInviteText(
        context: Context,
        username: String,
        updateConfig: AppUpdateConfig? = null
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, buildInviteMessage(context, username, updateConfig))
        }
        val chooser = Intent.createChooser(sendIntent, "Refer BaatCheet").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun buildInviteMessage(
        context: Context,
        username: String,
        updateConfig: AppUpdateConfig? = null
    ): String {
        val clean = username.trim().removePrefix("@")
        val targetVersion = if (updateConfig != null && updateConfig.latestVersionCode > BuildConfig.VERSION_CODE) {
            updateConfig.latestVersionName.ifBlank { BuildConfig.VERSION_NAME }
        } else {
            BuildConfig.VERSION_NAME
        }
        val base = if (clean.isNotBlank()) {
            context.getString(R.string.invite_share_text, targetVersion, clean)
        } else {
            context.getString(R.string.invite_share_text_no_handle, targetVersion)
        }
        val downloadUrl = updateConfig?.downloadUrl?.trim().orEmpty()
        return if (downloadUrl.startsWith("https://")) {
            "$base\n\nDownload latest APK (v$targetVersion): $downloadUrl"
        } else {
            base
        }
    }
}
