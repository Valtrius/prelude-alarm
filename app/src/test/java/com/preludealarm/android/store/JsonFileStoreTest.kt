package com.preludealarm.android.store

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonFileStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var unsaved = 0

    private fun store(file: File) = JsonFileStore(file, String.serializer(), onUnsaved = { unsaved++ }) { "default" }

    @Test
    fun `an update is read back by the next process`() = runBlocking {
        val file = File(folder.root, "files/value.json")
        store(file).update { "first" }
        store(file).update { "$it, second" }
        assertEquals("first, second", store(file).state.value)
        assertEquals(listOf("value.json"), file.parentFile!!.list()!!.toList())
        assertEquals(0, unsaved)
    }

    @Test
    fun `an update that cannot be written is still published, then written by the next one`() = runBlocking {
        // A file where the directory should be makes every write fail.
        val directory = folder.newFile("files")
        val file = File(directory, "value.json")
        val store = store(file)
        store.update { "first" }
        store.update { "second" }
        assertEquals("second", store.state.value)
        assertEquals(1, unsaved)

        directory.delete()
        store.update { it }
        assertEquals("second", store(file).state.value)
    }

    @Test
    fun `an unreadable file is kept aside`() {
        val file = folder.newFile("value.json").apply { writeText("{") }
        assertEquals("default", store(file).state.value)
        assertEquals("{", File(folder.root, "value.json.unreadable").readText())
    }
}
