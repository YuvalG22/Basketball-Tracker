package com.example.basketballtracker.features.games.data

import androidx.room.withTransaction
import com.example.basketballtracker.core.data.db.entities.eligibleFor
import com.example.basketballtracker.core.data.db.entities.needsSeasonReview
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.RosterEntity
import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.core.data.db.dao.GameDao
import com.example.basketballtracker.core.data.db.entities.GameEntity
import com.example.basketballtracker.core.data.db.entities.GameStatus
import com.example.basketballtracker.core.data.db.entities.GameSeason
import com.example.basketballtracker.core.data.remote.games.GameApi
import kotlinx.coroutines.flow.Flow

class GamesRepository(private val gameDao: GameDao, private val gameApi: GameApi, private val onChanged: () -> Unit = {}, private val database: AppDatabase? = null) {
    fun observeLastGameId(): Flow<Long?> = gameDao.observeLastGameId()

    suspend fun createGame(
        opponentName: String,
        isHomeGame: Boolean,
        roundNumber: Int,
        gameDateEpoch: Long,
        quarterLengthSec: Int,
        isPlayoff: Boolean,
        playoffStage: String?,
        playoffGameNumber: Int?,
        playerIds: List<Long>,
        starterIds: List<Long>,
        syncKey: String = java.util.UUID.randomUUID().toString()
    ): Long {

        val db = checkNotNull(database)
        val game = GameEntity(
            syncKey = syncKey,
            season = GameSeason.CURRENT,
            opponentName = opponentName,
            isHomeGame = isHomeGame,
            roundNumber = roundNumber,
            gameDateEpoch = gameDateEpoch,
            isPlayoff = isPlayoff,
            playoffStage = playoffStage,
            playoffGameNumber = playoffGameNumber,
            createdAt = System.currentTimeMillis(),
            quarterLengthSec = quarterLengthSec,
            clockSecRemaining = quarterLengthSec,
            quartersCount = 4,
            syncStatus = "PENDING",
            status = GameStatus.LIVE
        )

        val localId = db.withTransaction {
            // A committed start owns its lineup, even if a retry carries different selections.
            gameDao.getBySyncKey(syncKey)?.let { return@withTransaction it.id }
            require(quarterLengthSec > 0)
            val ids = validateLineup(db, playerIds, starterIds, game.season)
            val id = gameDao.insert(game)
            db.rosterDao().insertAll(ids.map { RosterEntity(id, it) })
            recordStarters(db, id, starterIds, quarterLengthSec)
            id
        }

        onChanged()

        return localId
    }

    suspend fun getById(id: Long): GameEntity? = gameDao.getById(id)

    suspend fun startScheduledGame(id: Long, playerIds: List<Long>, starterIds: List<Long>, quarterLengthSec: Int): Long {
        val db = checkNotNull(database)
        db.withTransaction {
            val game = checkNotNull(gameDao.getById(id)) { "Game unavailable" }
            check(!game.isDeleted) { "Game unavailable" }
            if (game.status == GameStatus.LIVE) return@withTransaction
            check(game.status == GameStatus.SCHEDULED) { "Game already finished" }
            val ids = validateLineup(db, playerIds, starterIds, game.season)
            require(quarterLengthSec > 0)
            db.rosterDao().insertAll(ids.map { RosterEntity(id, it) })
            gameDao.update(game.copy(status = GameStatus.LIVE, quarterLengthSec = quarterLengthSec,
                quartersCount = 4, currentPeriod = 1, clockSecRemaining = quarterLengthSec,
                teamScore = 0, opponentScore = 0,
                isClockRunning = false, lastClockStartedAt = null, syncStatus = "PENDING",
                localRevision = game.localRevision + 1, mutationKey = java.util.UUID.randomUUID().toString()))
            recordStarters(db, id, starterIds, quarterLengthSec)
        }
        onChanged()
        return id
    }

    private suspend fun validateLineup(db: AppDatabase, playerIds: List<Long>, starterIds: List<Long>, season: String): List<Long> {
        require(db.playerDao().currentPlayers().none { it.needsSeasonReview() }) { "Review the 26/27 team first" }
        val ids = playerIds.distinct()
        require(ids.size >= 5 && ids.all { db.playerDao().getPlayerById(it)?.eligibleFor(season) == true }) {
            "Select at least five available players"
        }
        require(starterIds.size == 5 && starterIds.distinct().size == 5 && starterIds.all { it in ids }) {
            "Select exactly five distinct starters from the roster"
        }
        return ids
    }

    private suspend fun recordStarters(db: AppDatabase, gameId: Long, starterIds: List<Long>, quarterLengthSec: Int) {
        // Each starter is an ordinary substitution with its own action group and undo.
        starterIds.forEach { playerId ->
            db.eventDao().recordAction(listOf(EventEntity(
                gameId = gameId, playerId = playerId, type = "SUB_IN", period = 1,
                clockSecRemaining = quarterLengthSec, createdAt = System.currentTimeMillis()
            )))
        }
    }

    fun observeGames(): Flow<List<GameEntity>> =
        gameDao.observeAllGames()

    fun observeGame(id: Long): Flow<GameEntity?> = gameDao.observeGame(id)

    fun observeGameEvents(id: Long): Flow<List<EventEntity>> = checkNotNull(database).eventDao().observeEvents(id)

    suspend fun saveScheduledResult(gameId: Long, teamScore: Int, opponentScore: Int) {
        require(teamScore >= 0 && opponentScore >= 0 && teamScore != opponentScore) {
            "Enter nonnegative scores with a winner."
        }
        val db = checkNotNull(database)
        db.withTransaction {
            val game = checkNotNull(gameDao.getById(gameId)) { "Game unavailable" }
            check(!game.isDeleted) { "Game unavailable" }
            check(game.status == GameStatus.SCHEDULED || game.status == GameStatus.FINISHED) {
                "This game is already in progress."
            }
            check(db.eventDao().getEvents(gameId).isEmpty()) { "This game has recorded events." }
            gameDao.update(game.copy(teamScore = teamScore, opponentScore = opponentScore,
                status = GameStatus.FINISHED, isClockRunning = false, lastClockStartedAt = null,
                syncStatus = "PENDING", localRevision = game.localRevision + 1,
                mutationKey = java.util.UUID.randomUUID().toString()))
        }
        onChanged()
    }

    suspend fun updateGameResult(gameId: Long, teamScore: Int, opponentScore: Int) {
        gameDao.updateGameResult(gameId, teamScore, opponentScore)
        onChanged()
    }

    suspend fun deleteGame(gameId: Long) {
        gameDao.markAsDeleted(gameId)
        onChanged()
    }

    suspend fun updateGameStatus(gameId: Long, status: String) {
        gameDao.updateGameStatus(gameId, status)
        onChanged()
    }

    private var lastClockRequest = 0L

    suspend fun updateLiveState(
        gameId: Long,
        period: Int,
        secRemaining: Int,
        isRunning: Boolean,
        lastStartedAt: Long?
    ) {
        val write: suspend () -> Unit = {
            gameDao.updateLiveState(gameId, period, secRemaining, isRunning, lastStartedAt)
            database?.eventDao()?.refreshPossession(gameId)
        }
        if (database != null) database.withTransaction { write() } else write()
        val now = android.os.SystemClock.elapsedRealtime()
        if (!isRunning || now - lastClockRequest >= 5_000) {
            lastClockRequest = now
            onChanged()
        }
    }

    suspend fun finishGame(
        gameId: Long,
        teamScore: Int,
        opponentScore: Int,
        period: Int? = null,
        seconds: Int? = null
    ) {
        gameDao.finishGame(
            gameId = gameId,
            teamScore = teamScore,
            opponentScore = opponentScore,
            status = GameStatus.FINISHED,
            period = period,
            seconds = seconds
        )
        onChanged()
    }
}
