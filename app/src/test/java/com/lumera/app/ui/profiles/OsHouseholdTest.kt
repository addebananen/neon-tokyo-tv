package com.lumera.app.ui.profiles

import com.lumera.app.ui.profiles.OsHousehold.One
import com.lumera.app.ui.profiles.OsHousehold.Plan
import org.junit.Assert.assertEquals
import org.junit.Test

class OsHouseholdTest {
    private val homes = listOf(One("a", "Adrian"), One("d", "Daniel"))

    @Test fun aNewBoxMakesEveryoneAndAsksNobody() =
        assertEquals(Plan(null, listOf("a", "d")), OsHousehold.plan(homes, "a", emptyMap(), emptyMap()))

    @Test fun theOneWhoseHomeItIsWatches() {
        assertEquals(Plan(2, emptyList()), OsHousehold.plan(homes, "d", mapOf(1 to "Adrian", 2 to "Daniel"), mapOf("a" to 1, "d" to 2)))
        // (by the same name too, as Home's Continue watching finds them)
        assertEquals(Plan(7, emptyList()), OsHousehold.plan(homes, "a", mapOf(7 to " adrian", 8 to "Guest"), emptyMap()))
    }

    @Test fun peopleTheBoxNeverMadeAreAskedAsBefore() =
        assertEquals(Plan(null, emptyList()), OsHousehold.plan(homes, "a", mapOf(3 to "Films"), emptyMap()))

    @Test fun someoneNewOnHomeComesAlongAndOneTakenAwayStaysAway() {
        assertEquals(Plan(1, listOf("d")), OsHousehold.plan(homes, "a", mapOf(1 to "Adrian"), mapOf("a" to 1)))
        assertEquals(Plan(1, emptyList()), OsHousehold.plan(homes, "a", mapOf(1 to "Adrian"), mapOf("a" to 1, "d" to 2)))
    }

    @Test fun aNewNameOnHomeKeepsTheirFilms() =
        assertEquals(Plan(1, emptyList()), OsHousehold.plan(listOf(One("a", "Addi")), "a", mapOf(1 to "Adrian"), mapOf("a" to 1)))
}
