package `is`.xyz.mpv.profiles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileManagerTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun cleanUp() {
        ProfileManager.setActive(ctx, ProfileManager.LEGACY_ID)
        ProfileManager.all(ctx).filter { !it.isLegacy }.forEach { ProfileManager.delete(ctx, it.id) }
    }

    @Test
    fun legacyProfileCannotBeDeleted() {
        assertFalse(ProfileManager.delete(ctx, ProfileManager.LEGACY_ID))
    }

    @Test
    fun namesAreValidated() {
        assertNull(ProfileManager.create(ctx, "   ", 0))
        assertNotNull(ProfileManager.create(ctx, "Alex", 1))
        assertNull(ProfileManager.create(ctx, "alex", 2)) // case-insensitive duplicate
    }

    @Test
    fun profileCountIsCapped() {
        var i = 0
        while (ProfileManager.all(ctx).size < ProfileManager.MAX_PROFILES)
            assertNotNull(ProfileManager.create(ctx, "P${i++}", i))
        assertNull(ProfileManager.create(ctx, "OneTooMany", 0))
    }

    @Test
    fun settingsAreIsolatedPerProfile() {
        val p = ProfileManager.create(ctx, "Isolated", 3)!!
        ProfileManager.setActive(ctx, p.id)
        ProfileManager.prefs(ctx).edit().putString("k", "v").commit()
        ProfileManager.setActive(ctx, ProfileManager.LEGACY_ID)
        assertNull(ProfileManager.prefs(ctx).getString("k", null))
    }

    @Test
    fun deletingActiveProfilePromotesAnother() {
        val p = ProfileManager.create(ctx, "Temp", 4)!!
        ProfileManager.setActive(ctx, p.id)
        assertTrue(ProfileManager.delete(ctx, p.id))
        assertNotEquals(p.id, ProfileManager.active(ctx).id)
    }
}
