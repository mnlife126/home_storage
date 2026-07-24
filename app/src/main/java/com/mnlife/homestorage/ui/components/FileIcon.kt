package com.mnlife.homestorage.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.ui.graphics.vector.ImageVector
import com.mnlife.homestorage.data.StorageFile
import com.mnlife.homestorage.util.FileTypes

fun iconFor(file: StorageFile): ImageVector = when (FileTypes.kindOf(file)) {
    FileTypes.Kind.FOLDER -> Icons.Filled.Folder
    FileTypes.Kind.VIDEO -> Icons.Filled.Movie
    FileTypes.Kind.AUDIO -> Icons.Filled.AudioFile
    FileTypes.Kind.IMAGE -> Icons.Filled.Image
    FileTypes.Kind.DOCUMENT -> Icons.Filled.Article
    FileTypes.Kind.ARCHIVE -> Icons.Filled.FolderZip
    FileTypes.Kind.OTHER -> Icons.Filled.InsertDriveFile
}
