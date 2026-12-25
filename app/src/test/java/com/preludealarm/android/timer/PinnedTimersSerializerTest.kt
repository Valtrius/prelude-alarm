package com.preludealarm.android.timer

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedTimersSerializerTest {
    private val serializer = PinnedTimersSerializer(TimerState.serializer(), "pinned")

    @Test
    fun `pinned timers saved by 0_7_0 get the id of their shortcut`() {
        val state = Json.decodeFromString(
            serializer,
            """{"timers":[{"id":4,"duration":300000,"label":"Tea"}],"pinned":[
                {"duration":300000,"label":"Tea","cue":null},
                {"duration":300000,"label":"Tea","cue":{"name":"tea-ready","retryWindowMinutes":15}},
                {"duration":60000,"label":""}
            ],"lastId":4}""",
        )
        assertEquals(listOf(RecentTimer(300_000, "Tea"), RecentTimer(300_000, "Tea", TimerCue("tea-ready")), RecentTimer(60_000)), state.pinned.map { it.asRecent })
        assertEquals(listOf("timer 300000 Tea", "1 timer 300000 Tea", "timer 60000 "), state.pinned.map { it.id })
        assertEquals(state, Json.decodeFromString(serializer, Json.encodeToString(serializer, state)))
    }
}
