package `is`.xyz.mpv

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import `is`.xyz.mpv.profiles.ProfilePickerActivity


class MainActivity : AppCompatActivity(R.layout.activity_main) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
       if (savedInstanceState == null && ProfilePickerActivity.shouldAskAtLaunch(this)) {
    startActivity(ProfilePickerActivity.intent(this, startup = true))
    finish()
    return
}


        supportActionBar?.setTitle(R.string.mpv_activity)

        showFirstLaunchMessage()

        // The original plan was to have the file/doc picker live as fragments
        // under here but that requires refactoring I'm really not willing to figure out now.
        // ~sfan5, 2022-06-30
        if (savedInstanceState == null) {
            with (supportFragmentManager.beginTransaction()) {
                setReorderingAllowed(true)
                add(R.id.fragment_container_view, MainScreenFragment())
                commit()
            }
        }
    }

    private fun showFirstLaunchMessage() {
        val prefs = getSharedPreferences("first_launch", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("hello_shown", false)) {
            Toast.makeText(this, R.string.hello_world, Toast.LENGTH_LONG).show()
            prefs.edit().putBoolean("hello_shown", true).apply()
        }
    }
}
