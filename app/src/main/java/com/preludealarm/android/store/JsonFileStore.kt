package com.preludealarm.android.store

import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** A value persisted as one JSON file, replaced atomically on every update. */
class JsonFileStore<T>(file: File, private val serializer: KSerializer<T>, default: () -> T) {
    private val file = AtomicFile(file)
    private val mutex = Mutex()
    private val _state = MutableStateFlow(load() ?: default())
    val state: StateFlow<T> = _state.asStateFlow()

    /** Applies [transform] under a lock and persists its result before publishing it. */
    suspend fun <R> updateAndGet(transform: (T) -> Pair<T, R>): R = mutex.withLock {
        val (value, result) = transform(_state.value)
        if (value != _state.value) {
            withContext(Dispatchers.IO) { write(value) }
            _state.value = value
        }
        result
    }

    suspend fun update(transform: (T) -> T) {
        updateAndGet { transform(it) to Unit }
    }

    private fun load(): T? = try {
        if (file.baseFile.exists()) JSON.decodeFromString(serializer, file.readFully().decodeToString()) else null
    } catch (e: Exception) {
        // Kept aside, since the next write replaces it.
        val copy = File(file.baseFile.path + ".unreadable")
        Log.e("JsonFileStore", "Unreadable ${file.baseFile}, starting empty and keeping it as $copy", e)
        runCatching { file.baseFile.copyTo(copy, overwrite = true) }
        null
    }

    private fun write(value: T) {
        file.baseFile.parentFile?.mkdirs()
        val stream = file.startWrite()
        try {
            stream.write(JSON.encodeToString(serializer, value).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
