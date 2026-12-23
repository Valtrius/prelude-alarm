package com.preludealarm.android.model

import com.preludealarm.android.schedule.Planner
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class ActivationsSerializerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "scheduler.json") }

    private fun store() = JsonFileStore(file, ActivationsSerializer(SchedulerState.serializer()), onUnsaved = {}) { SchedulerState() }

    @Test
    fun `reads what 0_4 saved, where alarms told whether they were on`() {
        file.writeText(
            """{"alarms":[
                {"id":1,"hour":6,"minute":30,"label":"Work","days":[1,2],"enabled":true,"silent":false,"resumeOn":"2026-12-28","dismissedEarly":null,"cues":[]},
                {"id":2,"hour":7,"minute":15,"label":"Gym","days":[2],"enabled":false,"silent":false,"resumeOn":null,"dismissedEarly":null,"cues":[]},
                {"id":3,"hour":9,"minute":0,"label":"Weekend","days":[6],"enabled":true,"silent":false,"resumeOn":null,"dismissedEarly":1797667200000,"cues":[]}
            ],"occurrences":[{"alarmId":1,"date":"2026-12-28","alarmTime":1798435800000,"cuesEnabled":true}],"lastId":3,"resumeOn":"2026-12-28"}""",
        )
        val state = store().state.value
        assertEquals(listOf("Work", "Gym", "Weekend"), state.alarms.map { it.label })
        assertEquals(listOf(Activation(1, resumeOn = LocalDate.of(2026, 12, 28)), Activation(3, dismissedEarly = 1797667200000)), state.activations)
        assertEquals(1798435800000, state.occurrence(1)!!.alarmTime)
        assertFalse(File(folder.root, "scheduler.json.unreadable").exists())
    }

    @Test
    fun `an alarm that is off stays so once saved`() = runBlocking {
        val planner = Planner(ZoneId.of("Europe/Paris"))
        val on = planner.save(SchedulerState(lastId = 1), Alarm(1, 7, 30, days = setOf(1)), now = 0)
        store().update { planner.setEnabled(on, 1, enabled = false, now = 0) }
        assertEquals(on.copy(activations = emptyList(), occurrences = emptyList()), store().state.value)
    }
}
