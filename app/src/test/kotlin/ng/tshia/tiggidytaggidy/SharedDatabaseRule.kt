package ng.tshia.tiggidytaggidy

import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment

/**
 * Empties the process's shared queue database before and after a test. `QueueDatabase.shared` is a
 * static of the JVM that keeps the first application it was given, so rows a test class leaves in
 * it are read by whichever class runs next, and the order of the classes is not fixed (CLAUDE.md,
 * "Background work in tests"; lesson of 2026-12-18, static state shared between test classes).
 * Every test class that names `QueueDatabase.shared` uses this rule:
 * `SharedDatabaseUsersUseItsRuleTest`.
 */
class SharedDatabaseRule : ExternalResource() {
    override fun before() = empty()

    override fun after() = empty()

    private fun empty() {
        val db = QueueDatabase.shared(RuntimeEnvironment.getApplication()).writableDatabase
        val tables =
            db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type = 'table' " +
                        "AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
                    null,
                )
                .use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
        db.beginTransaction()
        try {
            tables.forEach { db.execSQL("DELETE FROM \"$it\"") }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
