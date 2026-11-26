package com.example.basketballtracker.features.players.data

import com.example.basketballtracker.core.data.db.dao.PlayerDao
import com.example.basketballtracker.core.data.db.dao.PlayerStatSummary
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.core.data.mapper.toUploadDto
import com.example.basketballtracker.core.data.remote.RetrofitClient.playerApi
import com.example.basketballtracker.core.data.db.entities.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList

class PlayersRepository(private val playerDao: PlayerDao, private val onChanged: () -> Unit = {}) {
    fun observePlayers(): Flow<List<PlayerEntity>> = playerDao.observePlayers()

    suspend fun addPlayer(name: String, number: Int, photoUri: String? = null, season: String = GameSeason.CURRENT): Long {

        val player = PlayerEntity(
            seasonMemberships = com.google.gson.Gson().toJson(mapOf(season to "active")),
            name = name,
            number = number,
            syncStatus = "PENDING",
            photoUri = photoUri
        )

        val localId = playerDao.insert(player)

        onChanged()

        return localId
    }

    suspend fun updatePlayer(id: Long, name: String, number: Int, photoUri: String?) {
        playerDao.updateDetailsById(id, name, number, photoUri)
        onChanged()
    }

    suspend fun setMembership(id: Long, season: String, status: String) {
        require(status in listOf("active", "left", "excluded"))
        val player = playerDao.getPlayerById(id) ?: return
        playerDao.updateMemberships(id, com.google.gson.Gson().toJson(player.memberships() + (season to status)))
        onChanged()
    }

    suspend fun saveTeam(season: String, selected: Set<Long>) {
        playerDao.saveSeasonTeam(season, selected)
        onChanged()
    }

    suspend fun deletePlayer(id: Long) {
        playerDao.markDeleted(id)
        onChanged()
    }
}
