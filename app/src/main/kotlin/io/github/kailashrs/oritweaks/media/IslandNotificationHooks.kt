package io.github.kailashrs.oritweaks.media

import android.os.Bundle
import io.github.kailashrs.oritweaks.core.Features
import io.github.kailashrs.oritweaks.core.Hooks

/**
 * SystemUI hides an app's own media notification (MediaCoordinator's filter) when the control-center
 * music card covers it. On OriginOS 7 the filter checks VivoNotiMixMusicController.supportPkgList, the
 * whitelist the card plugin (com.vivo.musicmixcard) reports. Apps added to the island list get the card
 * too, so they are added to that list to avoid a duplicate player.
 *
 * Up to 17.2.13.3 the check is a method of its own, inMixMusicWhitelist. From 17.2.14.8 it is compiled
 * into the filter, so the apps are added where the plugin's report fills the list instead.
 * (OriginOS 6 filled the list from VivoMixMusicPlugin.Callback.mixMusicCallbackToQSCenter.)
 */
object IslandNotificationHooks {
    private const val CONTROLLER = "com.vivo.systemui.plugin.notification.VivoNotiMixMusicController"

    fun install(loader: ClassLoader) {
        val extra = Features.apps(Features.ISLAND_MUSIC)
        if (extra.isEmpty()) return
        val controller = Hooks.findClass(CONTROLLER, loader)
        val check = runCatching {
            Hooks.method(controller, "inMixMusicWhitelist", Int::class.javaPrimitiveType!!, String::class.java)
        }.getOrNull()
        if (check != null) {
            Hooks.hook(check) { chain ->
                if (chain.args[1] in extra) extend(chain.thisObject!!, extra)
                chain.proceed()
            }
            return
        }

        val callback = Hooks.findClass("$CONTROLLER\$pluginCallback$1", loader)
        val module = Hooks.findClass("com.android.systemui.plugins.VivoMixWidgetPlugin\$Module", loader)
        Hooks.hook(Hooks.method(callback, "onMixMusicInterfaceExtension", module, Int::class.javaPrimitiveType!!, Bundle::class.java)) { chain ->
            val result = chain.proceed()
            runCatching { extend(Hooks.get(chain.thisObject!!, "this$0")!!, extra) }
                .onFailure { Hooks.error("island music: card whitelist kept stock", it) }
            result
        }
    }

    private fun extend(controller: Any, extra: Collection<String>) {
        @Suppress("UNCHECKED_CAST")
        val whitelist = Hooks.get(controller, "supportPkgList") as MutableList<String>
        // An empty list means the card is off (or overseas): SystemUI keeps its own answer.
        if (whitelist.isEmpty()) return
        val added = extra.filter { it !in whitelist }
        if (added.isEmpty()) return
        whitelist.addAll(added)
        Hooks.info("island music: card whitelist += $added")
    }
}
