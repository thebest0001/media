package `is`.xyz.mpv.profiles

data class Profile(
    val id: String,
    val name: String,
    val avatarId: Int,
    val lastUsed: Long
) {
    /** The first profile keeps the app's original preferences file and resume folder. */
    val isLegacy: Boolean get() = id == ProfileManager.LEGACY_ID
}
