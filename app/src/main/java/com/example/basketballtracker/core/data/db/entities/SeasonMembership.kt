package com.example.basketballtracker.core.data.db.entities

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

fun PlayerEntity.memberships(): Map<String, String> = Gson().fromJson(seasonMemberships,
    object : TypeToken<Map<String, String>>() {}.type) ?: emptyMap()
fun PlayerEntity.belongsTo(season: String) = memberships()[season] in listOf("active", "left", "review-active")
fun PlayerEntity.eligibleFor(season: String) = !isDeleted && memberships()[season] == "active"
fun PlayerEntity.needsSeasonReview() = memberships()[GameSeason.CURRENT] in listOf("unreviewed", "review-active")
