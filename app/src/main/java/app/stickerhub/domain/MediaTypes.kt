package app.stickerhub.domain

import java.util.Locale

enum class MediaKind {
    IMAGE,
    GIF,
    VIDEO
}

data class MediaTypeInfo(
    val extension: String,
    val kind: MediaKind,
    val mime: String
)

object MediaTypes {

    private val EXTENSION_TABLE: Map<String, MediaTypeInfo> = mapOf(
        // Images
        "jpg" to MediaTypeInfo("jpg", MediaKind.IMAGE, "image/jpeg"),
        "jpeg" to MediaTypeInfo("jpeg", MediaKind.IMAGE, "image/jpeg"),
        "jpe" to MediaTypeInfo("jpe", MediaKind.IMAGE, "image/jpeg"),
        "png" to MediaTypeInfo("png", MediaKind.IMAGE, "image/png"),
        "gif" to MediaTypeInfo("gif", MediaKind.GIF, "image/gif"),
        "webp" to MediaTypeInfo("webp", MediaKind.IMAGE, "image/webp"),
        "bmp" to MediaTypeInfo("bmp", MediaKind.IMAGE, "image/bmp"),
        "wbmp" to MediaTypeInfo("wbmp", MediaKind.IMAGE, "image/vnd.wap.wbmp"),
        "heic" to MediaTypeInfo("heic", MediaKind.IMAGE, "image/heic"),
        "heif" to MediaTypeInfo("heif", MediaKind.IMAGE, "image/heif"),
        "avif" to MediaTypeInfo("avif", MediaKind.IMAGE, "image/avif"),
        "apng" to MediaTypeInfo("apng", MediaKind.IMAGE, "image/apng"),

        // Videos
        "mp4" to MediaTypeInfo("mp4", MediaKind.VIDEO, "video/mp4"),
        "m4v" to MediaTypeInfo("m4v", MediaKind.VIDEO, "video/x-m4v"),
        "mov" to MediaTypeInfo("mov", MediaKind.VIDEO, "video/quicktime"),
        "webm" to MediaTypeInfo("webm", MediaKind.VIDEO, "video/webm"),
        "mkv" to MediaTypeInfo("mkv", MediaKind.VIDEO, "video/x-matroska"),
        "3gp" to MediaTypeInfo("3gp", MediaKind.VIDEO, "video/3gpp"),
        "3gpp" to MediaTypeInfo("3gpp", MediaKind.VIDEO, "video/3gpp"),
        "avi" to MediaTypeInfo("avi", MediaKind.VIDEO, "video/x-msvideo"),
        "flv" to MediaTypeInfo("flv", MediaKind.VIDEO, "video/x-flv"),
        "wmv" to MediaTypeInfo("wmv", MediaKind.VIDEO, "video/x-ms-wmv"),
        "ts" to MediaTypeInfo("ts", MediaKind.VIDEO, "video/mp2t"),
        "mpg" to MediaTypeInfo("mpg", MediaKind.VIDEO, "video/mpeg"),
        "mpeg" to MediaTypeInfo("mpeg", MediaKind.VIDEO, "video/mpeg")
    )

    fun extractExtension(fileNameOrPath: String): String {
        val lastSlash = fileNameOrPath.lastIndexOf('/')
        val name = if (lastSlash >= 0) fileNameOrPath.substring(lastSlash + 1) else fileNameOrPath
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.length - 1) return ""
        return name.substring(lastDot + 1).lowercase(Locale.ROOT)
    }

    fun fromFileName(fileNameOrPath: String): MediaTypeInfo? {
        val ext = extractExtension(fileNameOrPath)
        if (ext.isEmpty()) return null
        return EXTENSION_TABLE[ext]
    }

    fun isSupported(fileNameOrPath: String): Boolean = fromFileName(fileNameOrPath) != null

    fun mimeForFileName(fileNameOrPath: String): String =
        fromFileName(fileNameOrPath)?.mime ?: "application/octet-stream"

    fun isPreviewSupported(fileNameOrPath: String, sdkInt: Int): Boolean {
        val ext = extractExtension(fileNameOrPath)
        return when (ext) {
            "heic", "heif" -> sdkInt >= 28
            "avif" -> sdkInt >= 31
            else -> true
        }
    }
}
