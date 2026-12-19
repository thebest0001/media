package `is`.xyz.mpv.profiles

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

object Avatars {
    // Keep this size equal to ProfileManager.AVATAR_COUNT.
    private val COLORS = intArrayOf(
        0xFFE50914.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(), 0xFFF9A825.toInt(),
        0xFF8E24AA.toInt(), 0xFF00897B.toInt(), 0xFFEF6C00.toInt(), 0xFF6D4C41.toInt()
    )

    fun color(avatarId: Int): Int = COLORS[avatarId.mod(COLORS.size)]

    fun circle(avatarId: Int, outlined: Boolean = false, fill: Int = color(avatarId)) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (outlined) setStroke(6, Color.WHITE)
        }
}
