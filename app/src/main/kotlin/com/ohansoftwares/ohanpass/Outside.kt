package com.ohansoftwares.ohanpass

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Ways in from outside the app: long-press shortcuts on the icon, and a Quick Settings tile.
 * They only say where to go; the vault still asks to be unlocked first.
 */
object Outside {
    const val ACTION = "com.ohansoftwares.ohanpass.OPEN"
    const val WHERE = "open"

    fun intent(c: Context, where: String): Intent =
        Intent(ACTION).setComponent(ComponentName(c, HomeActivity::class.java)).putExtra(WHERE, where)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /**
     * Codes and the Generator on a long press of the icon. Dynamic, so they follow the app's
     * name: a static shortcut belongs to one launcher alias and goes when it's switched off.
     */
    fun shortcuts(c: Context) {
        val sm = c.getSystemService(ShortcutManager::class.java) ?: return
        fun one(id: String, label: String, long: String, icon: Int, rank: Int) = ShortcutInfo.Builder(c, id)
            .setShortLabel(label).setLongLabel(long)
            .setIcon(Icon.createWithResource(c, icon))
            .setIntent(intent(c, id)).setRank(rank).build()
        runCatching {
            sm.dynamicShortcuts = listOf(
                one("codes", "Codes", "2FA codes", R.mipmap.shortcut_codes, 0),
                one("generator", "Generator", "Make a password", R.mipmap.shortcut_generator, 1),
            )
        }
    }
}

/** The Quick Settings tile: one tap opens the Codes tab. */
class CodesTile : TileService() {
    override fun onStartListening() {
        qsTile?.run { state = Tile.STATE_INACTIVE; label = "Codes"; subtitle = "OhanPass"; updateTile() }
    }

    override fun onClick() {
        val i = Outside.intent(this, "codes")
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }
}
