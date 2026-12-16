package ng.tshia.tiggidytaggidy.shell.settings

import android.content.SharedPreferences

/**
 * Preferences whose disk can be made to fail, as a full or broken disk makes it fail: like
 * Android's, the memory takes every edit, and `commit()` answers false while the disk does not.
 */
internal class FlakyPrefs(private val inner: SharedPreferences) : SharedPreferences by inner {
    @Volatile var failCommit = false

    override fun edit(): SharedPreferences.Editor = FlakyEditor(inner.edit())

    private inner class FlakyEditor(private val editor: SharedPreferences.Editor) :
        SharedPreferences.Editor by editor {
        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            editor.putString(key, value)
        }

        override fun remove(key: String?): SharedPreferences.Editor = apply { editor.remove(key) }

        override fun commit(): Boolean = editor.commit() && !failCommit
    }
}
