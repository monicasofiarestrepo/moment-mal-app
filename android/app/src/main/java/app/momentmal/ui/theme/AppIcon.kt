package app.momentmal.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The launcher icon follows the accent colour chosen in the app. The manifest declares one
 * launcher alias per [Accent] (`.LauncherLavendel`, …); exactly one is enabled at a time.
 * Only components whose state differs are touched, so calling this on every start is cheap
 * and does not make the launcher redraw.
 */
object AppIcon {
    fun aliasName(a: Accent) = "app.momentmal.Launcher" + a.name.lowercase().replaceFirstChar { it.uppercase() }

    fun apply(ctx: Context, accent: Accent) {
        val pm = ctx.packageManager
        // enable the new one first, so there is never a moment without a launcher entry
        val ordered = listOf(accent) + Accent.entries.filter { it != accent }
        for (a in ordered) {
            val component = ComponentName(ctx.packageName, aliasName(a))
            val wanted = if (a == accent) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val now = runCatching { pm.getComponentEnabledSetting(component) }.getOrNull() ?: continue
            val effective = if (now == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                // manifest default: only the purple alias is enabled
                if (a == Accent.LAVENDEL) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else now
            if (effective != wanted) {
                runCatching { pm.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP) }
            }
        }
    }
}
