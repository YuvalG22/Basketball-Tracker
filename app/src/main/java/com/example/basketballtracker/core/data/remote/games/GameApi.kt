package com.example.basketballtracker.core.data.remote.games

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Query
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface GameApi {

    @POST("games")
    suspend fun uploadGame(
        @Body game: GameUploadDto
    ): GameUploadResponse

    @PUT("games/{remoteId}")
    suspend fun updateGame(
        @Path("remoteId") remoteId: String,
        @Body body: GameUploadDto
    ): GameUploadResponse

    @POST("games/{remoteId}/heartbeat")
    suspend fun heartbeat(@Path("remoteId") remoteId: String, @Body body: LiveHeartbeat)

    @PATCH("games/score")
    suspend fun updateGameScore(@Body body: GameScoreUpdateDto)

    @GET("games")
    suspend fun getGames(@Query("includeDeleted") includeDeleted: Boolean = true): List<GameRemoteDto>

    @DELETE("games/{remoteId}")
    suspend fun deleteGameFromCloud(
        @Path("remoteId") remoteId: String
    )
}

data class GameUploadResponse(
    val remoteId: String,
    val serverVersion: Long = 0,
    val clientRevision: Long = 0,
    val isDeleted: Boolean = false
)

data class DeleteGameDto(
    val remoteId: String
)

data class GameScoreUpdateDto(
    val remoteId: String,
    val teamScore: Int,
    val opponentScore: Int
)
data class LiveHeartbeat(val period: Int, val remaining: Int, val running: Boolean, val clientRevision: Long, val publishClock: Boolean = false, val possession: String? = null, val possessionRecorded: Boolean = true,
    val foulState: LiveFoulState? = null, val foulStateRecorded: Boolean = true)
