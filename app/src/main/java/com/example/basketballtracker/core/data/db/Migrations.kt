package com.example.basketballtracker.core.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.impl.Migration_12_13
import androidx.work.impl.Migration_15_16

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            ALTER TABLE games 
            ADD COLUMN teamScore INTEGER NOT NULL DEFAULT 0
            """.trimIndent()
        )

        db.execSQL(
            """
            ALTER TABLE games 
            ADD COLUMN opponentScore INTEGER NOT NULL DEFAULT 0
            """.trimIndent()
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN teamScoreAtEvent INTEGER")
        db.execSQL("ALTER TABLE events ADD COLUMN opponentScoreAtEvent INTEGER")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE games ADD COLUMN isHomeGame INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN shotX REAL")
        db.execSQL("ALTER TABLE events ADD COLUMN shotY REAL")
        db.execSQL("ALTER TABLE events ADD COLUMN shotDistance REAL")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN remoteId TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING'")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE games ADD COLUMN remoteId TEXT")
        db.execSQL("ALTER TABLE games ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING'")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE players ADD COLUMN remoteId TEXT")
        db.execSQL("ALTER TABLE players ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING'")
        db.execSQL("ALTER TABLE roster ADD COLUMN remoteId TEXT")
        db.execSQL("ALTER TABLE roster ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING'")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_games_remoteId` ON `games` (`remoteId`)")

        // יצירת אינדקס ייחודי לטבלת players
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_players_remoteId` ON `players` (`remoteId`)")

        // יצירת אינדקס ייחודי לטבלת rosters
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rosters_remoteId` ON `roster` (`remoteId`)")

        // יצירת אינדקס ייחודי לטבלת events
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_events_remoteId` ON `events` (`remoteId`)")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN shotZone TEXT")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE games ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS player_season_stats (
                playerId INTEGER NOT NULL PRIMARY KEY,
                playerName TEXT NOT NULL,
                playerNumber INTEGER NOT NULL,
                gp INTEGER NOT NULL,
                pts INTEGER NOT NULL,
                ast INTEGER NOT NULL,
                rebTotal INTEGER NOT NULL,
                rebDef INTEGER NOT NULL,
                rebOff INTEGER NOT NULL,
                stl INTEGER NOT NULL,
                blk INTEGER NOT NULL,
                tov INTEGER NOT NULL,
                pf INTEGER NOT NULL,
                fgm INTEGER NOT NULL,
                fga INTEGER NOT NULL,
                threem INTEGER NOT NULL,
                threea INTEGER NOT NULL,
                ftm INTEGER NOT NULL,
                fta INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            ALTER TABLE games
            ADD COLUMN status TEXT NOT NULL DEFAULT 'FINISHED'
            """.trimIndent()
        )
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE events ADD COLUMN assistedByPlayerId INTEGER"
        )
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE games ADD COLUMN currentPeriod INTEGER NOT NULL DEFAULT 1"
        )

        db.execSQL(
            "ALTER TABLE games ADD COLUMN clockSecRemaining INTEGER NOT NULL DEFAULT 600"
        )

        db.execSQL(
            "ALTER TABLE games ADD COLUMN isClockRunning INTEGER NOT NULL DEFAULT 0"
        )

        db.execSQL(
            "ALTER TABLE games ADD COLUMN lastClockStartedAt INTEGER"
        )
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE games ADD COLUMN isPlayoff INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE games ADD COLUMN playoffStage TEXT"
        )
        db.execSQL(
            "ALTER TABLE games ADD COLUMN playoffGameNumber INTEGER"
        )
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE games ADD COLUMN season TEXT NOT NULL DEFAULT '25/26'")
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE players ADD COLUMN photoUri TEXT")
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE events DROP COLUMN shotZone"
        )
    }
}

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN actionGroupId TEXT DEFAULT NULL")
    }
}

val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS pending_actions (gameId INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(gameId))")
        listOf("games", "players", "events").forEach { table ->
            db.execSQL("ALTER TABLE $table ADD COLUMN syncKey TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE $table SET syncKey = lower(hex(randomblob(16)))")
            db.execSQL("ALTER TABLE $table ADD COLUMN localRevision INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $table ADD COLUMN serverVersion INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE UNIQUE INDEX index_${table}_syncKey ON $table(syncKey)")
        }
        listOf("games", "players").forEach { table ->
            db.execSQL("ALTER TABLE $table ADD COLUMN mutationKey TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE $table SET mutationKey = lower(hex(randomblob(16)))")
            db.execSQL("ALTER TABLE $table ADD COLUMN lastAttemptKey TEXT")
        }
        db.execSQL("ALTER TABLE events ADD COLUMN sourceOrder INTEGER")
        db.execSQL("UPDATE events SET sourceOrder = id")
        db.execSQL("ALTER TABLE players ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
        // Backfill local season labels to legacy server rows before the first download.
        db.execSQL("UPDATE games SET syncStatus = 'PENDING', localRevision = localRevision + 1 WHERE isDeleted = 0 AND syncStatus = 'SYNCED'")
    }
}

val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE players ADD COLUMN seasonMemberships TEXT NOT NULL DEFAULT '{}'")
        db.query("SELECT id FROM players").use { players ->
            while (players.moveToNext()) {
                val id = players.getLong(0)
                val memberships = mutableMapOf("26/27" to "unreviewed")
                db.query("SELECT DISTINCT g.season FROM roster r JOIN games g ON g.id=r.gameId WHERE r.playerId=? AND g.isDeleted=0", arrayOf<Any>(id)).use { seasons ->
                    while (seasons.moveToNext()) {
                        val season = seasons.getString(0)
                        memberships[season] = if (season == "26/27") "review-active" else "active"
                    }
                }
                db.execSQL("UPDATE players SET seasonMemberships=? WHERE id=?",
                    arrayOf<Any>(com.google.gson.Gson().toJson(memberships), id))
            }
        }
    }
}

val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN turnoverCause TEXT")
    }
}


val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_events_gameId_createdAt ON events(gameId, createdAt)")
    }
}

val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE games ADD COLUMN possession TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN possessionTeam TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN freeThrowNumber INTEGER")
        db.execSQL("ALTER TABLE events ADD COLUMN freeThrowTotal INTEGER")
        db.execSQL("ALTER TABLE events ADD COLUMN foulKind TEXT")
    }
}
