package dev.azagra.music.core

import dev.azagra.music.tools.SettingsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object AppIconManager {
    const val ICON_DEFAULT = "default"
    const val ICON_CLASSIC = "classic"
    const val ICON_DYNAMIC = "dynamic"
    const val ICON_MONO_WHITE = "mono_white"
    const val ICON_MONO_BLACK = "mono_black"

    val ALIAS_MAP = mapOf(
        ICON_DEFAULT to "dev.azagra.music.MainActivityDefault",
        ICON_CLASSIC to "dev.azagra.music.MainActivityClassic",
        ICON_DYNAMIC to "dev.azagra.music.MainActivityDynamic",
        ICON_MONO_WHITE to "dev.azagra.music.MainActivityMonoWhite",
        ICON_MONO_BLACK to "dev.azagra.music.MainActivityMonoBlack"
    )

    fun applyAppIcon(context: Context, iconKey: String) {
        val pm = context.packageManager
        val packageName = context.packageName

        // Ensure main activity component remains enabled
        runSafeUnit("AppIconManager", "enableMainActivity") {
            pm.setComponentEnabledSetting(
                ComponentName(packageName, "$packageName.ui.activities.MainActivity"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }

        // Enable chosen alias and disable the others
        ALIAS_MAP.forEach { (key, aliasClass) ->
            val targetState = if (key == iconKey) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runSafeUnit("AppIconManager", "setIconAlias($aliasClass)") {
                pm.setComponentEnabledSetting(
                    ComponentName(packageName, aliasClass),
                    targetState,
                    PackageManager.DONT_KILL_APP
                )
            }
        }

        SettingsManager.getInstance(context).appIcon = iconKey
    }

    fun getCurrentIcon(context: Context): String {
        return SettingsManager.getInstance(context).appIcon
    }
}
