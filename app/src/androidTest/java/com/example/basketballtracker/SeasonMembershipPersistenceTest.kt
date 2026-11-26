package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.players.data.PlayersRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SeasonMembershipPersistenceTest {
    @Test fun reviewAndDepartureKeepHistoricalRecordsAndIdentity() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.playerDao()
            val id = dao.insert(PlayerEntity(name = "Returning", number = 7,
                seasonMemberships = "{\"25/26\":\"active\",\"26/27\":\"unreviewed\"}"))
            val former = dao.insert(PlayerEntity(name = "Former", number = 8,
                seasonMemberships = "{\"25/26\":\"active\",\"26/27\":\"unreviewed\"}"))
            val eventId = db.eventDao().insert(EventEntity(gameId = 10, playerId = id,
                type = "TWO_MADE", period = 1, clockSecRemaining = 100, createdAt = 0))
            db.rosterDao().insert(RosterEntity(gameId = 10, playerId = id))
            val repo = PlayersRepository(dao)
            repo.saveTeam("26/27", setOf(id))
            assertTrue(dao.getPlayerById(id)!!.eligibleFor("26/27"))
            assertFalse(dao.getPlayerById(former)!!.belongsTo("26/27"))
            assertTrue(dao.getPlayerById(former)!!.belongsTo("25/26"))
            repo.setMembership(id, "26/27", "left")
            val left = dao.getPlayerById(id)!!
            assertTrue(left.belongsTo("26/27"))
            assertFalse(left.eligibleFor("26/27"))
            repo.saveTeam("26/27", setOf(id))
            assertEquals("left", dao.getPlayerById(id)!!.memberships()["26/27"])
            assertEquals(id, db.eventDao().getById(eventId)!!.playerId)
            assertFalse(dao.getPlayerById(id)!!.isDeleted)
            repo.setMembership(id, "26/27", "active")
            assertTrue(dao.getPlayerById(id)!!.eligibleFor("26/27"))
        } finally { db.close() }
    }
}
