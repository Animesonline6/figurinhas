package com.kleu.figurinhas

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** Provider no formato que o WhatsApp exige para ler pacotes de figurinhas. */
class StickerProvider : ContentProvider() {

    private lateinit var authority: String
    private lateinit var matcher: UriMatcher

    override fun onCreate(): Boolean {
        authority = context!!.packageName + ".stickers"
        matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(authority, "metadata", METADATA)
            addURI(authority, "metadata/*", METADATA_ONE)
            addURI(authority, "stickers/*", STICKERS)
            addURI(authority, "stickers_asset/*/*", ASSET)
        }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val pack = StickerStore.load(context!!)
        return when (matcher.match(uri)) {
            METADATA, METADATA_ONE -> packCursor(pack)
            STICKERS -> stickersCursor(pack)
            else -> throw IllegalArgumentException("URI desconhecida: $uri")
        }
    }

    private fun packCursor(pack: StickerStore.Pack): Cursor {
        val c = MatrixCursor(
            arrayOf(
                "sticker_pack_identifier",
                "sticker_pack_name",
                "sticker_pack_publisher",
                "sticker_pack_icon",
                "android_play_store_link",
                "ios_app_download_link",
                "sticker_pack_publisher_email",
                "sticker_pack_publisher_website",
                "sticker_pack_privacy_policy_website",
                "sticker_pack_license_agreement_website",
                "image_data_version",
                "whatsapp_will_not_cache_stickers",
                "animated_sticker_pack",
            )
        )
        c.addRow(
            arrayOf<Any?>(
                StickerStore.PACK_ID,
                pack.name,
                StickerStore.PUBLISHER,
                StickerStore.TRAY_FILE,
                "", "", "", "", "", "",
                pack.version.toString(),
                0,
                0,
            )
        )
        return c
    }

    private fun stickersCursor(pack: StickerStore.Pack): Cursor {
        val c = MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text"))
        pack.stickers.forEach { c.addRow(arrayOf<Any?>(it, "😀", "Figurinha")) }
        return c
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        if (matcher.match(uri) != ASSET) return null
        val name = uri.pathSegments.lastOrNull() ?: return null
        val dir = StickerStore.dir(context!!)
        val file = File(dir, name)
        // impede acesso a arquivos fora da pasta do pacote
        if (!file.canonicalPath.startsWith(dir.canonicalPath + File.separator) || !file.exists()) return null
        return AssetFileDescriptor(
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
            0,
            AssetFileDescriptor.UNKNOWN_LENGTH,
        )
    }

    override fun getType(uri: Uri): String = when (matcher.match(uri)) {
        METADATA -> "vnd.android.cursor.dir/vnd.$authority.metadata"
        METADATA_ONE -> "vnd.android.cursor.item/vnd.$authority.metadata"
        STICKERS -> "vnd.android.cursor.dir/vnd.$authority.stickers"
        ASSET -> if (uri.lastPathSegment?.endsWith(".png") == true) "image/png" else "image/webp"
        else -> throw IllegalArgumentException("URI desconhecida: $uri")
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Somente leitura")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Somente leitura")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("Somente leitura")

    private companion object {
        const val METADATA = 1
        const val METADATA_ONE = 2
        const val STICKERS = 3
        const val ASSET = 4
    }
}
