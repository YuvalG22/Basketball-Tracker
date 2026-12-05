package com.example.basketballtracker

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.MIGRATION_24_25
import org.junit.Assert.*
import org.junit.Test

class TurnoverMigrationTest {
    @Test fun addingTurnoverCausePreservesExistingEventsWithAnUnknownCause() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null).callback(object : SupportSQLiteOpenHelper.Callback(24) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE events(id INTEGER PRIMARY KEY, type TEXT NOT NULL)")
                    db.execSQL("INSERT INTO events(id,type) VALUES(1,'TOV')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        try {
            val db = helper.writableDatabase
            MIGRATION_24_25.migrate(db)
            db.query("SELECT id,type,turnoverCause FROM events").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
                assertEquals("TOV", cursor.getString(1))
                assertTrue(cursor.isNull(2))
                assertFalse(cursor.moveToNext())
            }
            db.execSQL("INSERT INTO events(id,type,turnoverCause) VALUES(2,'OPP_TOV','STEAL')")
        } finally {
            helper.close()
        }
    }
}
