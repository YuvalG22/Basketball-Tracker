package com.example.basketballtracker.core.data.mapper

import com.example.basketballtracker.core.data.db.entities.GameEntity
import com.example.basketballtracker.core.data.remote.games.GameRemoteDto
import com.example.basketballtracker.core.data.remote.games.GameUploadDto

fun GameEntity.toUploadDto(): GameUploadDto {
    return GameUploadDto(
        localId = id,
        possession = possession,
        opponentName = opponentName,
        isHomeGame = isHomeGame,
        roundNumber = roundNumber,
        isPlayoff = isPlayoff,
        playoffStage = playoffStage,
        playoffGameNumber = playoffGameNumber,
        gameDateEpoch = gameDateEpoch,
        createdAt = createdAt,
        quarterLengthSec = quarterLengthSec,
        quartersCount = quartersCount,
        teamScore = teamScore,
        opponentScore = opponentScore,
        status = status,
        currentPeriod = currentPeriod,
        clockSecRemaining = clockSecRemaining,
        isClockRunning = isClockRunning,
        lastClockStartedAt = lastClockStartedAt,
        syncKey = syncKey,
        clientRevision = localRevision,
        expectedServerVersion = serverVersion,
        mutationKey = mutationKey,
        season = season,
    )
}

fun GameRemoteDto.toEntity(): GameEntity {
    return GameEntity(
        id = local_id ?: 0,
        possession = possession,
        opponentName = opponent_name,
        isHomeGame = is_home_game,
        roundNumber = round_number,
        isPlayoff = is_playoff,
        playoffStage = playoff_stage,
        playoffGameNumber = playoff_game_number,
        gameDateEpoch = game_date_epoch,
        createdAt = created_at,
        quarterLengthSec = quarter_length_sec,
        quartersCount = quarters_count,
        teamScore = team_score,
        opponentScore = opponent_score,
        remoteId = id,
        syncStatus = "SYNCED",
        status = status,
        currentPeriod = current_period,
        clockSecRemaining = clock_sec_remaining,
        isClockRunning = is_clock_running,
        lastClockStartedAt = last_clock_started_at
    )
}