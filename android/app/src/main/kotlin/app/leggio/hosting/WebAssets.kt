package app.leggio.hosting

import android.content.Context
import java.io.File

/**
 * The browser pages are packaged as APK assets (`web` = reader, `web-library` = library) but the server serves a
 * directory: they are copied to `filesDir/webroot/{reader,library}/dist` whenever the installed app changes.
 */
class WebAssets(
    private val context: Context,
) {
    @Synchronized
    fun root(): File {
        val root = File(context.filesDir, "webroot")
        val stamp = File(root, ".version")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val version = info.lastUpdateTime.toString()
        if (stamp.takeIf { it.isFile }?.readText() != version) {
            root.deleteRecursively()
            copy("web", File(root, "reader/dist"))
            copy("web-library", File(root, "library/dist"))
            stamp.writeText(version)
        }
        return root
    }

    private fun copy(
        asset: String,
        target: File,
    ) {
        val children = context.assets.list(asset).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(asset).use { input -> target.outputStream().use { input.copyTo(it) } }
        } else {
            target.mkdirs()
            children.forEach { copy("$asset/$it", File(target, it)) }
        }
    }
}
