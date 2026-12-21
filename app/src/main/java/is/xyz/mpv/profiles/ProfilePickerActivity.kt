package `is`.xyz.mpv.profiles

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.BackgroundPlaybackService
import `is`.xyz.mpv.MainActivity
import `is`.xyz.mpv.R

class ProfilePickerActivity : AppCompatActivity() {
    private lateinit var list: RecyclerView
    private val adapter = ProfileAdapter()
    private var startup = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile_picker)
        startup = intent.getBooleanExtra(EXTRA_STARTUP, false)

        list = findViewById(R.id.profileList)
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        list.layoutManager = GridLayoutManager(this, maxOf(2, (widthDp / 160).toInt()))
        list.adapter = adapter

        findViewById<CheckBox>(R.id.askOnLaunch).apply {
            isChecked = ProfileManager.askOnLaunch(this@ProfilePickerActivity)
            setOnCheckedChangeListener { _, checked ->
                ProfileManager.setAskOnLaunch(this@ProfilePickerActivity, checked)
            }
        }
        refresh()
    }

    // Menu key on a remote = same as long-press on the focused tile.
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            (currentFocus?.tag as? Profile)?.let { showManage(it); return true }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun refresh() {
        val profiles = ProfileManager.all(this)
        val activeId = ProfileManager.active(this).id
        adapter.submit(profiles, activeId)
        val idx = profiles.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        list.post { list.findViewHolderForAdapterPosition(idx)?.itemView?.requestFocus() }
    }

    // ---------- switching ----------

    private fun select(p: Profile) {
        val current = ProfileManager.active(this)
        if (p.id == current.id && !startup) { finish(); return }
        // setActive() requires that playback is stopped first.
        if (p.id != current.id) stopService(Intent(this, BackgroundPlaybackService::class.java))
        if (!ProfileManager.setActive(this, p.id)) { refresh(); return }
        restartMain()
    }

    private fun restartMain() {
        askedThisProcess = true
        // New task so every prefs/resume lookup rebinds to the active profile.
        startActivity(Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    // ---------- add / edit ----------

    private fun nextAvatarId(): Int {
        val used = ProfileManager.all(this).map { it.avatarId }.toSet()
        return (0 until ProfileManager.AVATAR_COUNT).firstOrNull { it !in used } ?: 0
    }

    private fun showEditor(existing: Profile?) {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        var avatar = existing?.avatarId ?: nextAvatarId()

        val input = EditText(this).apply {
            setSingleLine()
            hint = getString(R.string.profile_name_hint)
            filters = arrayOf(InputFilter.LengthFilter(ProfileManager.MAX_NAME_LENGTH))
            setText(existing?.name.orEmpty())
            setSelection(text.length)
        }

        val swatches = GridLayout(this).apply { columnCount = 4 }
        val swatchViews = ArrayList<TextView>()
        fun paint() = swatchViews.forEachIndexed { i, v ->
            v.background = Avatars.circle(i, outlined = i == avatar)
            v.text = if (i == avatar) "\u2713" else ""
        }
        repeat(ProfileManager.AVATAR_COUNT) { i ->
            val v = TextView(this).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = dp(44); height = dp(44); setMargins(dp(6), dp(6), dp(6), dp(6))
                }
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 20f
                isFocusable = true
                isClickable = true
                setOnClickListener { avatar = i; paint() }
                scaleOnFocus()
            }
            swatchViews += v
            swatches.addView(v)
        }
        paint()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
            addView(swatches)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) R.string.profile_add else R.string.profile_edit)
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)   // overridden below to keep dialog open on error
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString()
                val error = ProfileManager.validateName(this, name, existing?.id)
                if (error != null) {
                    input.error = getString(
                        if (error == ProfileManager.NameError.EMPTY) R.string.profile_name_empty
                        else R.string.profile_name_taken)
                    return@setOnClickListener
                }
                val ok = if (existing == null)
                    ProfileManager.create(this, name, avatar) != null
                else
                    ProfileManager.update(this, existing.id, name, avatar)
                if (ok) { dialog.dismiss(); refresh() }
            }
        }
        dialog.show()
    }

    // ---------- manage / delete ----------

    private fun showManage(p: Profile) {
        val items = if (p.isLegacy)
            arrayOf(getString(R.string.profile_edit))
        else
            arrayOf(getString(R.string.profile_edit), getString(R.string.profile_delete))
        AlertDialog.Builder(this).setTitle(p.name).setItems(items) { _, which ->
            if (which == 0) showEditor(p) else confirmDelete(p)
        }.show()
    }

    private fun confirmDelete(p: Profile) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.profile_delete_confirm, p.name))
            .setPositiveButton(R.string.profile_delete) { _, _ ->
                val wasActive = ProfileManager.active(this).id == p.id
                if (wasActive) stopService(Intent(this, BackgroundPlaybackService::class.java))
                if (ProfileManager.delete(this, p.id)) {
                    // delete() has already promoted another profile if this one was active.
                    if (wasActive) restartMain() else refresh()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ---------- adapter ----------

    private inner class ProfileAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var profiles: List<Profile> = emptyList()
        private var activeId = ""

        fun submit(p: List<Profile>, active: String) {
            profiles = p; activeId = active; notifyDataSetChanged()
        }

        private fun showAddTile() = profiles.size < ProfileManager.MAX_PROFILES

        override fun getItemCount() = profiles.size + if (showAddTile()) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : RecyclerView.ViewHolder(
                LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false)
            ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val v = holder.itemView
            val avatarView = v.findViewById<TextView>(R.id.avatar)
            val nameView = v.findViewById<TextView>(R.id.name)

            if (position == profiles.size) {            // "Add profile" tile
                avatarView.background = Avatars.circle(0, fill = Color.DKGRAY)
                avatarView.text = "+"
                nameView.setText(R.string.profile_add)
                v.tag = null
                v.setOnClickListener { showEditor(null) }
                v.setOnLongClickListener(null)
                v.isLongClickable = false
            } else {
                val p = profiles[position]
                avatarView.background = Avatars.circle(p.avatarId, outlined = p.id == activeId)
                avatarView.text = p.name.take(1).uppercase()
                nameView.text = p.name
                v.tag = p
                v.setOnClickListener { select(p) }
                v.setOnLongClickListener { showManage(p); true }
            }
            v.scaleOnFocus()
        }
    }

    companion object {
        private const val EXTRA_STARTUP = "startup"
        @Volatile private var askedThisProcess = false

        /** True once per app launch when the user enabled "ask which profile at startup". */
        fun shouldAskAtLaunch(ctx: Context): Boolean =
            !askedThisProcess && ProfileManager.askOnLaunch(ctx) && ProfileManager.all(ctx).size > 1

        fun intent(ctx: Context, startup: Boolean = false) =
            Intent(ctx, ProfilePickerActivity::class.java).putExtra(EXTRA_STARTUP, startup)
    }
}

private fun View.scaleOnFocus() {
    setOnFocusChangeListener { v, focused ->
        val s = if (focused) 1.12f else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
    }
}
