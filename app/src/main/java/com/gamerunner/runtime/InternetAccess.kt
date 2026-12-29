package com.gamerunner.runtime

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import com.gamerunner.storage.GameInfo

/** Authorization belongs to the exact installed package version, not the JS origin alone. */
object InternetAccess {
    private fun prefs(context: Context) = context.getSharedPreferences("game_internet", Context.MODE_PRIVATE)
    private fun version(game: GameInfo) = game.fingerprint.ifBlank { "legacy-html" }
    fun enabled(context: Context, game: GameInfo): Boolean =
        prefs(context).getString(game.id,null) == version(game)
    fun revoke(context: Context, id: String) { prefs(context).edit().remove(id).apply() }
    fun confirm(activity: Activity, game: GameInfo, after: () -> Unit) {
        val current=enabled(activity,game)
        AlertDialog.Builder(activity)
            .setTitle(if(current) "Disable internet access?" else "Allow internet access?")
            .setMessage(if(current)
                "This game will return to offline mode. Reloading closes any current room."
            else
                "Allow ${game.name} to contact HTTPS/WSS services, including remote scripts and APIs? " +
                "It may send game data, selected files or saved data to those services, and may use mobile data. " +
                "Remote scripts run with this game's privileges. Only enable this for a game you trust. " +
                "Browser CORS and TLS checks still apply. This permission is separate from native online rooms.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton(if(current) "Disable" else "Allow") { _,_ ->
                if(current) revoke(activity,game.id)
                else prefs(activity).edit().putString(game.id,version(game)).apply()
                after()
            }.show()
    }
}
