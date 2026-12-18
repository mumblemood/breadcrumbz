package de.breadcrumbz.app.ui.trips

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContract

/**
 * Öffnet die Android-Fotoauswahl und bittet dabei um die Ortsdaten der Fotos.
 * Seit dem Google-Update vom August 2026 fragt die Auswahl dann einmal
 * „Standortinformationen einbeziehen?“. Ältere Handys ohne diese Auswahl
 * bekommen den bisherigen Datei-Dialog.
 *
 * In der Fotoauswahl erscheinen auch Google-Fotos-Bilder aus der Cloud, wenn
 * Google Fotos dort als Cloud-Mediathek eingestellt ist.
 */
class PickPhotosWithLocation : ActivityResultContract<Unit, List<Uri>>() {

    override fun createIntent(context: Context, input: Unit): Intent =
        if (isPhotoPickerAvailable()) {
            Intent(ACTION_PICK_IMAGES).apply {
                type = "image/*"
                putExtra(EXTRA_PICK_IMAGES_MAX, maxPickCount())
                putExtra(EXTRA_REQUEST_LOCATION, true)
            }
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val result = LinkedHashSet<Uri>()
        intent.data?.let { result.add(it) }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index).uri?.let { result.add(it) }
            }
        }
        return result.toList()
    }

    companion object {
        private const val ACTION_PICK_IMAGES = "android.provider.action.PICK_IMAGES"
        private const val EXTRA_PICK_IMAGES_MAX = "android.provider.extra.PICK_IMAGES_MAX"

        /** MediaStore.EXTRA_REQUEST_LOCATION_METADATA_ACCESS (neu, daher als Text). */
        private const val EXTRA_REQUEST_LOCATION =
            "android.provider.extra.REQUEST_LOCATION_METADATA_ACCESS"

        /** Die System-Fotoauswahl gibt es ab Android 13, per Update auch ab Android 11. */
        fun isPhotoPickerAvailable(): Boolean = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> true
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                runCatching { SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2 }
                    .getOrDefault(false)
            else -> false
        }

        @SuppressLint("NewApi")
        private fun maxPickCount(): Int =
            runCatching { MediaStore.getPickImagesMaxLimit() }.getOrDefault(50).coerceAtLeast(2)
    }
}
