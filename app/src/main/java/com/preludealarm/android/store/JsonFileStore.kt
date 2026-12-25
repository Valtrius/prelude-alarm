package com.preludealarm.android.store

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * A value persisted as one JSON file, replaced atomically on every update. A value that cannot be written, such as
 * when the storage is full, is still published so that alarms keep ringing, and the next update writes it again.
 */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    /** Called when updates stop being saved, not for each one that is not. */
    private val onUnsaved: () -> Unit,
    /** Called when what was saved cannot be read, which leaves the default value. */
    private val onUnreadable: () -> Unit = {},
    default: () -> T,
) {
    private val mutex = Mutex()
    private var unsaved = false
    private val _state = MutableStateFlow(load() ?: default())
    val state: StateFlow<T> = _state.asStateFlow()

    /** Applies [transform] under a lock and persists its result before publishing it. */
    suspend fun <R> updateAndGet(transform: (T) -> Pair<T, R>): R = mutex.withLock {
        val (value, result) = transform(_state.value)
        if (value != _state.value || unsaved) {
            // Otherwise a caller cancelled during the write would leave the file ahead of the state.
            withContext(NonCancellable) {
                val saved = withContext(Dispatchers.IO) { write(value) }
                _state.value = value
                if (!saved && !unsaved) onUnsaved()
                unsaved = !saved
            }
        }
        result
    }

    suspend fun update(transform: (T) -> T) {
        updateAndGet { transform(it) to Unit }
    }

    private fun load(): T? = try {
        if (file.exists()) JSON.decodeFromString(serializer, file.readText()) else null
    } catch (e: Exception) {
        // Kept aside, since the next write replaces it.
        val copy = File(file.path + ".unreadable")
        Log.e("JsonFileStore", "Unreadable $file, starting empty and keeping it as $copy", e)
        val _ = runCatching { file.copyTo(copy, overwrite = true) }
        onUnreadable()
        null
    }

    private fun write(value: T): Boolean {
        val next = File(file.path + ".new")
        return try {
            file.parentFile?.mkdirs()
            FileOutputStream(next).use { stream ->
                stream.write(JSON.encodeToString(serializer, value).encodeToByteArray())
                stream.fd.sync()
            }
            Files.move(next.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
            true
        } catch (e: IOException) {
            Log.e("JsonFileStore", "Could not write $file", e)
            next.delete()
            false
        }
    }

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
