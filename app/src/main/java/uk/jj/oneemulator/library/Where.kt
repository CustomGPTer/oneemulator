package uk.jj.oneemulator.library

import android.net.Uri
import android.provider.DocumentsContract

/**
 * Where a document is, as one line. The phone's own storage names its documents by their path, so a game's name and the
 * files beside it can be told from its address alone. Other places give nothing but a number: Downloads in the picker's
 * side menu is one, and so are some file managers and cloud drives. For those the folder's own number and the file's name
 * are written after the address ("…/document/msf%3A68?in=msd%3A66&n=Kyff.nes"), or the game couldn't be started: an
 * engine goes by the end of a file's name, and looks for a disc's tracks beside it.
 */
object Where {
    private val note = Regex("\\?in=[^&#]*&n=[^#]*")

    fun of(uri: Uri, parent: String, name: String): String {
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault("")
        return if (name.isEmpty() || tail(id) == name) uri.toString() else "$uri?in=${Uri.encode(parent)}&n=${Uri.encode(name)}"
    }

    /** The address alone, which is what a game's identity goes by. Whatever follows '#' (a file in an archive) is kept. */
    fun plain(location: String): String = if (location.startsWith("content://")) note.replaceFirst(location, "") else location
    /** What Android can open. */
    fun uri(location: String): Uri = Uri.parse(plain(location))
    fun name(location: String): String = Uri.parse(location).let { u -> u.query?.let { runCatching { u.getQueryParameter("n") }.getOrNull() } ?: runCatching { tail(DocumentsContract.getDocumentId(u)) }.getOrDefault(location.substringAfterLast('/')) }
    /** The folder's own document, where it was written down. */
    fun folder(location: String): String? = Uri.parse(location).let { u -> u.query?.let { runCatching { u.getQueryParameter("in") }.getOrNull() } }

    private fun tail(id: String) = id.substringAfterLast('/').substringAfterLast(':')
}
