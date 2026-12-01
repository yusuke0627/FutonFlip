package com.futonflip.server

import android.content.res.AssetManager

/**
 * 静的Webアセット（assets/web/ 配下）を読み込むプロバイダ。
 * テスト時にAndroidのAssetManagerへ依存せず差し替え可能にする。
 */
fun interface WebAssetProvider {
    fun load(relativePath: String): ByteArray?
}

/**
 * Androidのassets/web/ディレクトリから静的ファイルを読み込む実装。
 */
class AndroidWebAssetProvider(
    private val assetManager: AssetManager,
    private val baseDir: String = "web",
) : WebAssetProvider {
    override fun load(relativePath: String): ByteArray? {
        val sanitized = sanitizeAssetPath(relativePath) ?: return null
        return runCatching {
            assetManager.open("$baseDir/$sanitized").use { it.readBytes() }
        }.getOrNull()
    }
}

/**
 * パストラバーサルを防ぎつつ相対パスを正規化する。
 */
internal fun sanitizeAssetPath(rawPath: String): String? {
    val trimmed = rawPath.trimStart('/')
    val target = if (trimmed.isEmpty()) "index.html" else trimmed
    val segments = target.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
        return null
    }
    return segments.joinToString("/")
}
