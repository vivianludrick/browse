package com.vivianludrick.browse.data.downloads

import com.vivianludrick.browse.data.model.Download

/** Coarse file type, used for the leading icon and the Downloads filter. */
enum class FileKind { IMAGE, VIDEO, AUDIO, PDF, DOCUMENT, CODE, ARCHIVE, APK, OTHER }

private val documentExt = setOf("doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "epub", "pages", "numbers", "key")
private val codeExt = setOf("aar", "jar", "js", "mjs", "ts", "json", "xml", "html", "htm", "css", "kt", "java", "py", "sh", "c", "cpp", "h", "go", "rs", "swift", "yml", "yaml", "toml", "gradle")
private val archiveExt = setOf("zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar", "zst")
private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")
private val videoExt = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "3gp")
private val audioExt = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "mid")

val Download.extension: String get() = fileName.substringAfterLast('.', "").lowercase()

val Download.kind: FileKind
  get() {
    val mime = mimeType.lowercase()
    val ext = extension
    return when {
      mime == "application/vnd.android.package-archive" || ext == "apk" -> FileKind.APK
      mime == "application/pdf" || ext == "pdf" -> FileKind.PDF
      mime.startsWith("image/") || ext in imageExt -> FileKind.IMAGE
      mime.startsWith("video/") || ext in videoExt -> FileKind.VIDEO
      mime.startsWith("audio/") || ext in audioExt -> FileKind.AUDIO
      ext in codeExt -> FileKind.CODE
      ext in archiveExt || mime in setOf("application/zip", "application/x-7z-compressed", "application/x-rar-compressed", "application/gzip", "application/x-tar") -> FileKind.ARCHIVE
      ext in documentExt || mime.startsWith("text/") || mime.contains("msword") || mime.contains("officedocument") || mime.contains("opendocument") -> FileKind.DOCUMENT
      else -> FileKind.OTHER
    }
  }

/** Downloads screen filter (tune menu). */
enum class DownloadFilter(val label: String) {
  ALL("All"),
  DOCUMENTS("Documents"),
  IMAGES("Images"),
  VIDEO("Video"),
  AUDIO("Audio"),
  ARCHIVES("Archives"),
  OTHER("Other");

  fun matches(download: Download): Boolean {
    val kind = download.kind
    return when (this) {
      ALL -> true
      DOCUMENTS -> kind == FileKind.PDF || kind == FileKind.DOCUMENT
      IMAGES -> kind == FileKind.IMAGE
      VIDEO -> kind == FileKind.VIDEO
      AUDIO -> kind == FileKind.AUDIO
      ARCHIVES -> kind == FileKind.ARCHIVE || kind == FileKind.APK || download.extension in setOf("aar", "jar")
      OTHER -> kind == FileKind.OTHER || (kind == FileKind.CODE && download.extension !in setOf("aar", "jar"))
    }
  }
}
