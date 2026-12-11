package com.example.basketballtracker.core.data.remote.events

import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Query
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface EventApi {
    @POST("events/acknowledgements")
    suspend fun acknowledgements(@Body keys: List<String>): List<EventAcknowledgement>

    @POST("events/batch")
    suspend fun uploadEvents(@Body events: List<EventUploadDto>): List<EventUploadResponse>
    @POST("events/delete")
    suspend fun deleteEvents(@Body events: List<EventDeleteDto>): EventDeleteResponse


    @POST("events")
    suspend fun uploadEvent(
        @Body event: EventUploadDto
    ): EventUploadResponse

    @GET("events")
    suspend fun getEvents(@Query("includeDeleted") includeDeleted: Boolean = true): List<EventRemoteDto>

    @DELETE("events/{remoteId}")
    suspend fun deleteEvent(
        @Path("remoteId") remoteId: String
    )
}

data class EventUploadResponse(
    val remoteId: String,
    val serverVersion: Long = 0,
    val gameServerVersion: Long? = null,
    val clientRevision: Long = 0,
    val isDeleted: Boolean = false
)

data class EventRemoteDto(
    val id: String,

    @SerializedName("local_id")
    val local_id: Long?,

    @SerializedName("local_game_id")
    val local_game_id: Long?,

    @SerializedName("local_player_id")
    val local_player_id: Long?,

    @SerializedName("game_remote_id")
    val game_remote_id: String?,

    @SerializedName("player_remote_id")
    val player_remote_id: String?,

    val type: String,
    val period: Int,

    @SerializedName("clock_sec_remaining")
    val clock_sec_remaining: Int,

    @SerializedName("created_at")
    val created_at: Long,

    @SerializedName("team_score_at_event")
    val team_score_at_event: Int?,

    @SerializedName("opponent_score_at_event")
    val opponent_score_at_event: Int?,

    @SerializedName("shot_x")
    val shot_x: Float?,

    @SerializedName("shot_y")
    val shot_y: Float?,

    @SerializedName("shot_distance")
    val shot_distance: Float?,

    @SerializedName("shot_zone")
    val shot_zone: String?,

    @SerializedName("assisted_by_player_id")
    val assisted_by_player_id: Long?,

    @SerializedName("assisted_by_player_remote_id")
    val assisted_by_player_remote_id: String?,
    val action_group_id: String? = null,
    val turnover_cause: String? = null,
    val possession_team: String? = null,
    val free_throw_number: Int? = null,
    val free_throw_total: Int? = null,
    val foul_kind: String? = null,
    val sync_key: String? = null,
    val server_version: Long = 0,
    val is_deleted: Boolean = false,)
 data class EventDeleteDto(val syncKey: String, val remoteId: String?, val gameRemoteId: String? = null, val expectedGameVersion: Long? = null)

data class EventDeleteResponse(val success: Boolean, val gameVersions: Map<String, Long> = emptyMap())

data class EventAcknowledgement(val syncKey: String, val remoteId: String, val gameRemoteId: String, val gameServerVersion: Long?, val isDeleted: Boolean)
