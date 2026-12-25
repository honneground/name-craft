package com.namecraft.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.ui.graphics.vector.ImageVector
import com.namecraft.model.FileItem

/** Broad kinds of files, told apart by icon and by color. No hue means gray. */
internal enum class FileKind(val icon: ImageVector, val hue: Double?, private val extensions: String = "") {
    FOLDER(Icons.Rounded.Folder, 75.0),
    IMAGE(Icons.Rounded.Image, 255.0, "jpg jpeg png gif webp heic heif avif bmp tif tiff svg raw dng cr2 cr3 nef arw orf rw2 psd ico"),
    VIDEO(Icons.Rounded.Movie, 300.0, "mp4 mov mkv avi webm m4v wmv flv mpg mpeg 3gp mts"),
    AUDIO(Icons.Rounded.MusicNote, 350.0, "mp3 wav flac aac m4a ogg opus wma aiff mid"),
    PDF(Icons.Rounded.PictureAsPdf, 25.0, "pdf"),
    TABLE(Icons.Rounded.TableChart, 155.0, "xls xlsx xlsm ods csv tsv numbers"),
    TEXT(Icons.Rounded.Description, 225.0, "txt md rtf doc docx odt pages log tex epub ppt pptx odp key srt"),
    ARCHIVE(Icons.Rounded.FolderZip, 55.0, "zip rar 7z tar gz bz2 xz zst jar iso"),
    CODE(Icons.Rounded.Code, 185.0, "kt kts java js ts tsx jsx py c cpp h hpp cs go rs rb php swift html css scss json xml yml yaml toml sh ps1 bat sql"),
    OTHER(Icons.AutoMirrored.Rounded.InsertDriveFile, null);

    companion object {
        private val byExtension = entries.flatMap { kind -> kind.extensions.split(' ').map { it to kind } }.toMap()

        fun of(item: FileItem): FileKind =
            if (item.isDirectory) FOLDER
            else byExtension[item.name.substringAfterLast('.', "").lowercase().ifEmpty { "?" }] ?: OTHER
    }
}
