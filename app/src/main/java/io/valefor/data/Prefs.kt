package io.valefor.data

import android.content.Context
import androidx.core.content.edit

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("valefor", Context.MODE_PRIVATE)

    /** Pausa mínima entre peticiones a Instagram (segundos). */
    var minDelaySec: Int
        get() = sp.getInt("min_delay", 3)
        set(v) = sp.edit { putInt("min_delay", v) }

    var clipboardDetect: Boolean
        get() = sp.getBoolean("clip_detect", true)
        set(v) = sp.edit { putBoolean("clip_detect", v) }

    var lastClipboard: String?
        get() = sp.getString("last_clip", null)
        set(v) = sp.edit { putString("last_clip", v) }

    var lastClipStamp: Long
        get() = sp.getLong("last_clip_stamp", 0L)
        set(v) = sp.edit { putLong("last_clip_stamp", v) }

    /** Cuentas vinculadas con sus sesiones, cifradas con [Vault]. */
    var accountsSealed: String?
        get() = sp.getString("accounts", null)
        set(v) = sp.edit { if (v == null) remove("accounts") else putString("accounts", v) }

    var activeAccount: String?
        get() = sp.getString("active_account", null)
        set(v) = sp.edit { putString("active_account", v) }

    /** Las descargas antiguas (Pictures/ y Movies/) ya se movieron a DCIM/Valefor. */
    var galleryMigrated: Boolean
        get() = sp.getBoolean("gallery_migrated", false)
        set(v) = sp.edit { putBoolean("gallery_migrated", v) }

    /** Solo para migrar desde la 0.2.0, que guardaba un único perfil. */
    var profile: Profile?
        get() {
            val user = sp.getString("user", null)
            val name = sp.getString("user_name", null)
            if (user == null && name == null) return null
            return Profile(user, name, sp.getString("user_pic", null))
        }
        set(v) = sp.edit {
            if (v == null) {
                remove("user"); remove("user_name"); remove("user_pic")
            } else {
                putString("user", v.username); putString("user_name", v.fullName); putString("user_pic", v.picUrl)
            }
        }
}
