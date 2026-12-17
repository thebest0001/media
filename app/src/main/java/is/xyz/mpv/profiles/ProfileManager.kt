package `is`.xyz.mpv.profiles

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.preference.PreferenceFragmentCompat
import `is`.xyz.mpv.R
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.UUID

object ProfileManager {
    private const val TAG = "mpv-profiles"
    const val LEGACY_ID = "default"
    const val MAX_PROFILES = 5
    const val MAX_NAME_LENGTH = 20
    const val AVATAR_COUNT = 8

    private const val STORE = "profiles"
    private const val KEY_LIST = "list"
    private const val KEY_ACTIVE = "active"
    private const val KEY_ASK_ON_LAUNCH = "ask_on_launch"

    enum class NameError { EMPTY, TAKEN }

    private class State(val profiles: List<Profile>, val activeId: String)

    private val lock = Any()
    private var state: State? = null

    private fun store(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    // ---------- reading ----------

    fun all(ctx: Context): List<Profile> = synchronized(lock) { load(ctx).profiles }

    fun active(ctx: Context): Profile = synchronized(lock) {
        val s = load(ctx)
        s.profiles.firstOrNull { it.id == s.activeId } ?: s.profiles.first()
    }

    fun askOnLaunch(ctx: Context): Boolean = store(ctx).getBoolean(KEY_ASK_ON_LAUNCH, false)

    fun setAskOnLaunch(ctx: Context, value: Boolean) {
        store(ctx).edit().putBoolean(KEY_ASK_ON_LAUNCH, value).apply()
    }

    // ---------- where a profile's data lives ----------

    /** Preferences file name. The legacy profile uses the file the app always used. */
    fun prefsName(ctx: Context, profile: Profile = active(ctx)): String =
        if (profile.isLegacy) "${ctx.packageName}_preferences" else "profile_${profile.id}"

    /** Drop-in replacement for getDefaultSharedPreferences(). */
    fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(prefsName(ctx), Context.MODE_PRIVATE)

    /** Private folder for per-profile files (recent list, etc.). */
    fun dataDir(ctx: Context, profile: Profile = active(ctx)): File =
        File(ctx.applicationContext.filesDir, "profiles/${profile.id}").apply { mkdirs() }

    /** null for the legacy profile: mpv keeps its default watch_later folder, so old resume data survives. */
    fun watchLaterDir(ctx: Context): File? {
        val p = active(ctx)
        if (p.isLegacy) return null
        return File(dataDir(ctx, p), "watch_later").apply { mkdirs() }
    }

    // ---------- changing ----------

    fun cleanName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH).trim()

    fun validateName(ctx: Context, name: String, exceptId: String? = null): NameError? {
        val n = cleanName(name)
        if (n.isEmpty()) return NameError.EMPTY
        val taken = all(ctx).any { it.id != exceptId && it.name.equals(n, ignoreCase = true) }
        return if (taken) NameError.TAKEN else null
    }

    fun create(ctx: Context, name: String, avatarId: Int): Profile? = synchronized(lock) {
        val s = load(ctx)
        if (s.profiles.size >= MAX_PROFILES || validateName(ctx, name) != null) return null
        val p = Profile(
            UUID.randomUUID().toString().replace("-", ""),
            cleanName(name),
            avatarId.coerceIn(0, AVATAR_COUNT - 1),
            System.currentTimeMillis()
        )
        commit(ctx, s.profiles + p, s.activeId)
        p
    }

    fun update(ctx: Context, id: String, name: String, avatarId: Int): Boolean = synchronized(lock) {
        val s = load(ctx)
        if (s.profiles.none { it.id == id } || validateName(ctx, name, id) != null) return false
        val updated = s.profiles.map {
            if (it.id == id) it.copy(name = cleanName(name), avatarId = avatarId.coerceIn(0, AVATAR_COUNT - 1))
            else it
        }
        commit(ctx, updated, s.activeId)
        true
    }

    /** Callers must make sure playback is stopped before switching. */
    fun setActive(ctx: Context, id: String): Boolean = synchronized(lock) {
        val s = load(ctx)
        if (s.profiles.none { it.id == id }) return false
        val now = System.currentTimeMillis()
        commit(ctx, s.profiles.map { if (it.id == id) it.copy(lastUsed = now) else it }, id)
        true
    }

    /** The first ("legacy") profile and the last remaining profile cannot be deleted. */
    fun delete(ctx: Context, id: String): Boolean = synchronized(lock) {
        val s = load(ctx)
        val target = s.profiles.firstOrNull { it.id == id } ?: return false
        if (target.isLegacy || s.profiles.size <= 1) return false
        val remaining = s.profiles.filter { it.id != id }
        val newActive = if (s.activeId == id) remaining.maxByOrNull { it.lastUsed }!!.id else s.activeId
        commit(ctx, remaining, newActive)
        wipe(ctx, target)
        true
    }

    // ---------- internals ----------

    private fun wipe(ctx: Context, p: Profile) {
        val app = ctx.applicationContext
        val name = prefsName(app, p)
        app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        File(File(app.applicationInfo.dataDir, "shared_prefs"), "$name.xml").delete()
        File(app.filesDir, "profiles/${p.id}").deleteRecursively()
    }

       private fun parse(raw: String): List<Profile>? = try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Profile(o.getString("id"), o.getString("name"), o.optInt("avatar", 0), o.optLong("last", 0L))
        }
    } catch (e: JSONException) {
        Log.e(TAG, "Profile list unreadable, resetting: $e")
        null
    }

    private fun load(ctx: Context): State {
        state?.let { return it }
        val sp = store(ctx)
        val stored = sp.getString(KEY_LIST, null)?.let { parse(it) }?.takeIf { it.isNotEmpty() }
        val list = stored ?: listOf(
            Profile(
                LEGACY_ID,
                ctx.applicationContext.getString(R.string.profile_default_name),
                0,
                System.currentTimeMillis()
            )
        )
        val activeId = sp.getString(KEY_ACTIVE, null)
            ?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
        if (stored == null) commit(ctx, list, activeId)
        return State(list, activeId).also { state = it }
    }

    private fun commit(ctx: Context, profiles: List<Profile>, activeId: String) {
        val arr = JSONArray()
        profiles.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("avatar", it.avatarId)
                    .put("last", it.lastUsed)
            )
        }
        store(ctx).edit().putString(KEY_LIST, arr.toString()).putString(KEY_ACTIVE, activeId).commit()
        state = State(profiles, activeId)
    }
}

/** Call first thing in onCreatePreferences(), before setPreferencesFromResource(). */
fun PreferenceFragmentCompat.useProfilePreferences() {
    preferenceManager.sharedPreferencesName = ProfileManager.prefsName(requireContext())
}
