package io.valefor.data

import android.content.Context
import androidx.core.content.edit

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("valefor", Context.MODE_PRIVATE)

    /** Cuentas favoritas (JSON, ver [FavoritesCodec]). */
    var favorites: String?
        get() = sp.getString("favorites", null)
        set(v) = sp.edit { putString("favorites", v) }

    /** Carpeta de estados de WhatsApp concedida (URI del árbol SAF), por paquete. */
    fun waTree(pkg: String): String? = sp.getString("wa_tree_$pkg", null)

    fun setWaTree(pkg: String, uri: String?) = sp.edit { if (uri == null) remove("wa_tree_$pkg") else putString("wa_tree_$pkg", uri) }

    /** Pausa mínima entre peticiones a Instagram (segundos). */
    var minDelaySec: Int
        get() = sp.getInt("min_delay", 3)
        set(v) = sp.edit { putInt("min_delay", v) }

    /** "Botín reciente" agrupado por creador en vez de por orden de descarga. */
    var lootGrouped: Boolean
        get() = sp.getBoolean("loot_grouped", true)
        set(v) = sp.edit { putBoolean("loot_grouped", v) }

    /** Última pestaña de plataforma visitada (clave de [PlatformTab]). */
    var activeTab: String?
        get() = sp.getString("active_tab", null)
        set(v) = sp.edit { if (v == null) remove("active_tab") else putString("active_tab", v) }

    /** Cuántas descargas recuerda "Botín reciente" (0 = ninguna). */
    var historyLimit: Int
        get() = sp.getInt("history_limit", 50)
        set(v) = sp.edit { putInt("history_limit", v) }

    /** Al compartir desde Instagram, descargar todo sin preguntar. */
    var quickShare: Boolean
        get() = sp.getBoolean("quick_share", false)
        set(v) = sp.edit { putBoolean("quick_share", v) }

    /** Vídeos en la mejor calidad (DASH, 1080p) en vez del MP4 directo. */
    var maxQuality: Boolean
        get() = sp.getBoolean("max_quality", true)
        set(v) = sp.edit { putBoolean("max_quality", v) }

    /** Guardar en DCIM/Valefor/<cuenta> en vez de todo junto. */
    var perAccountFolder: Boolean
        get() = sp.getBoolean("per_account_folder", false)
        set(v) = sp.edit { putBoolean("per_account_folder", v) }

    /** Pedir huella o PIN del móvil para abrir Valefor. */
    var appLock: Boolean
        get() = sp.getBoolean("app_lock", false)
        set(v) = sp.edit { putBoolean("app_lock", v) }

    var updateCheck: Boolean
        get() = sp.getBoolean("update_check", true)
        set(v) = sp.edit { putBoolean("update_check", v) }

    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(v) = sp.edit { putLong("last_update_check", v) }

    /** Versión nueva cuyo aviso se cerró: no se vuelve a mostrar. */
    var dismissedVersion: String?
        get() = sp.getString("dismissed_version", null)
        set(v) = sp.edit { putString("dismissed_version", v) }

    /** Versión nueva para la que ya se mostró la notificación inicial (luego queda solo la alerta discreta). */
    var notifiedUpdateVersion: String?
        get() = sp.getString("notified_update_version", null)
        set(v) = sp.edit { if (v == null) remove("notified_update_version") else putString("notified_update_version", v) }

    /** Última versión nueva conocida (JSON de [Release]) para mostrar la alerta discreta al instante. */
    var cachedUpdate: String?
        get() = sp.getString("cached_update", null)
        set(v) = sp.edit { if (v == null) remove("cached_update") else putString("cached_update", v) }

    /** Cuentas de Instagram buscadas manualmente en historias (JSON, ver [StorySuggestions]). */
    var manualStoryCreators: String?
        get() = sp.getString("manual_story_creators", null)
        set(v) = sp.edit { if (v == null) remove("manual_story_creators") else putString("manual_story_creators", v) }

    /** Cuentas vistas anteriormente en la bandeja de Instagram para autocompletar búsquedas (JSON). */
    var seenStoryCreators: String?
        get() = sp.getString("seen_story_creators", null)
        set(v) = sp.edit { if (v == null) remove("seen_story_creators") else putString("seen_story_creators", v) }

    /** Ya se pidió el permiso de notificaciones (Android 13+): no se insiste. */
    var notificationsAsked: Boolean
        get() = sp.getBoolean("notif_asked", false)
        set(v) = sp.edit { putBoolean("notif_asked", v) }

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

    /** Cuentas de Facebook vinculadas, igual que [accountsSealed] pero para esa red. */
    var fbAccountsSealed: String?
        get() = sp.getString("fb_accounts", null)
        set(v) = sp.edit { if (v == null) remove("fb_accounts") else putString("fb_accounts", v) }

    var activeFbAccount: String?
        get() = sp.getString("active_fb_account", null)
        set(v) = sp.edit { putString("active_fb_account", v) }

    /** Cuentas de X (Twitter) vinculadas, cifradas con [Vault]. */
    var xAccountsSealed: String?
        get() = sp.getString("x_accounts", null)
        set(v) = sp.edit { if (v == null) remove("x_accounts") else putString("x_accounts", v) }

    var activeXAccount: String?
        get() = sp.getString("active_x_account", null)
        set(v) = sp.edit { putString("active_x_account", v) }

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
