package app.vitune.android.utils

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.media.MediaMuxer
import android.media.MediaFormat
import android.media.MediaExtractor
import android.media.MediaCodec
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import app.vitune.android.Database
import app.vitune.android.R
import app.vitune.android.service.PrecacheService
import app.vitune.android.service.isLocal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Songs the user saved as real files in the phone's Music folder (the "Downloads" tab).
 *
 * The audio is first fetched into the player's cache by [PrecacheService] (the same path the
 * app already used), then copied out of the cache into `Music/ViTune`. The cache alone is the
 * "Offline" tab: the app may evict it, while the copied file stays until the user removes it.
 */
@OptIn(UnstableApi::class)
object DeviceDownloads {
    private const val PREFS = "device_downloads"
    private const val KEY_PENDING = "pending"
    private const val FILE_PREFIX = "file:"
    const val FOLDER = "ViTune"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val exportLock = Mutex()
    private val exporting = mutableSetOf<String>()

    private lateinit var prefs: SharedPreferences

    private val mutableSaved = MutableStateFlow<Map<String, String>>(emptyMap())

    /** mediaId -> uri of the file on the phone. */
    val saved: StateFlow<Map<String, String>> = mutableSaved.asStateFlow()

    private val mutablePending = MutableStateFlow<Set<String>>(emptySet())

    /** mediaIds being fetched or copied right now. */
    val pending: StateFlow<Set<String>> = mutablePending.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mutableSaved.value = prefs.all
            .filterKeys { it.startsWith(FILE_PREFIX) }
            .mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix(FILE_PREFIX) to it } }
            .toMap()
        mutablePending.value = prefs.getStringSet(KEY_PENDING, emptySet()).orEmpty().toSet()
    }

    fun isSaved(mediaId: String) = mediaId in mutableSaved.value
    fun isPending(mediaId: String) = mediaId in mutablePending.value

    private fun setPending(transform: (Set<String>) -> Set<String>) {
        mutablePending.update(transform)
        prefs.edit { putStringSet(KEY_PENDING, mutablePending.value) }
    }

    /**
     * Below Android 10 writing to the Music folder needs the storage permission. Returns false
     * (and asks for it) when it is missing, so the caller does nothing until the user allows it.
     */
    private fun ensureLegacyPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) return true
        context.activityOrNull()?.let { ActivityCompat.requestPermissions(it, arrayOf(permission), 0) }
        context.toast(context.getString(R.string.device_download_permission))
        return false
    }

    /**
     * Saves the songs to the phone; already saved ones are skipped. A song still marked as running
     * is asked for again, so one that got stuck (e.g. the app was closed) can be retried.
     */
    fun download(context: Context, mediaItems: List<MediaItem>) {
        init(context)
        val wanted = mediaItems
            .filter { !it.isLocal && !isSaved(it.mediaId) }
            .distinctBy { it.mediaId }
        if (wanted.isEmpty()) return
        if (!ensureLegacyPermission(context)) return

        setPending { it + wanted.map(MediaItem::mediaId) }
        wanted.forEach { PrecacheService.scheduleCache(context.applicationContext, it) }
        context.toast(
            if (wanted.size == 1) context.getString(R.string.device_download_started)
            else context.getString(R.string.device_download_started_many, wanted.size)
        )
    }

    fun download(context: Context, mediaItem: MediaItem) = download(context, listOf(mediaItem))

    /** Called by [PrecacheService] when a song is fully in the cache. */
    fun onCached(context: Context, cache: Cache, mediaId: String) {
        init(context)
        if (!isPending(mediaId)) return
        synchronized(exporting) { if (!exporting.add(mediaId)) return }
        scope.launch {
            val result = exportLock.withLock {
                if (isSaved(mediaId)) null
                else runCatching { export(context.applicationContext, cache, mediaId) }
            }
            synchronized(exporting) { exporting.remove(mediaId) }
            setPending { it - mediaId }
            if (result == null) return@launch
            result
                .onSuccess { uri ->
                    mutableSaved.update { it + (mediaId to uri.toString()) }
                    prefs.edit { putString(FILE_PREFIX + mediaId, uri.toString()) }
                    // One message when the last of a batch is done, not one per song.
                    if (mutablePending.value.isEmpty()) mainToast(context, context.getString(R.string.device_download_done))
                }
                .onFailure {
                    it.printStackTrace()
                    mainToast(context, context.getString(R.string.device_download_failed))
                }
        }
    }

    /** Called by [PrecacheService] when fetching a song failed. */
    fun onFailed(context: Context, mediaId: String) {
        init(context)
        if (isPending(mediaId)) setPending { it - mediaId }
    }

    /** Deletes the file from the phone. The song stays in the library (and in Offline, if cached). */
    fun remove(context: Context, mediaId: String) {
        init(context)
        val uri = mutableSaved.value[mediaId]?.let(Uri::parse) ?: return
        scope.launch {
            val deleted = runCatching { deleteFile(context, uri) }.getOrDefault(false)
            forget(mediaId)
            mainToast(
                context,
                context.getString(if (deleted) R.string.device_download_removed else R.string.device_download_remove_manually)
            )
        }
    }

    private fun forget(mediaId: String) {
        mutableSaved.update { it - mediaId }
        prefs.edit { remove(FILE_PREFIX + mediaId) }
    }

    /** Drops songs whose file the user deleted outside the app (e.g. in the file manager). */
    fun prune(context: Context) {
        init(context)
        scope.launch {
            mutableSaved.value.forEach { (mediaId, uri) ->
                if (!exists(context, Uri.parse(uri))) forget(mediaId)
            }
        }
    }

    private fun exists(context: Context, uri: Uri): Boolean = if (uri.scheme == "file") {
        uri.path?.let { File(it).exists() } ?: false
    } else runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            ?.use { it.moveToFirst() }
    }.getOrNull() ?: true // unknown: keep it rather than hide a file that is there

    private fun deleteFile(context: Context, uri: Uri): Boolean = if (uri.scheme == "file") {
        val path = uri.path ?: return false
        File(path).delete().also {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        }
    } else context.contentResolver.delete(uri, null, null) > 0

    private suspend fun export(context: Context, cache: Cache, mediaId: String): Uri {
        val song = Database.song(mediaId).firstOrNull()
        val title = song?.title?.takeIf { it.isNotBlank() } ?: mediaId
        val artist = song?.artistsText?.takeIf { it.isNotBlank() }
        val baseName = listOfNotNull(artist, title).joinToString(" - ").safeFileName()

        // Copy the cached audio to a private temporary file first: it can be checked and,
        // when needed, converted before anything appears in the Music folder.
        val temp = File(context.cacheDir, "device-export").apply { mkdirs() }.resolve("$mediaId.tmp")
        try {
            copyFromCache(cache, mediaId, temp)
            val head = ByteArray(12)
            val headLength = temp.inputStream().use { it.read(head) }.coerceAtLeast(0)
            check(headLength > 0) { "Empty audio for $mediaId" }
            val (extension, mimeType) = audioType(head, headLength)

            return when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                    saveToMusicFolder(context, baseName, extension, mimeType) { out -> temp.inputStream().use { it.copyTo(out) } }

                // Android's Music folder does not take WebM, so its Opus audio is moved
                // unchanged (no quality loss) into an Ogg file, which every player reads.
                extension == "webm" -> saveToMediaStore(context, "$baseName.ogg", "audio/ogg", title, artist) { uri ->
                    remuxToOgg(context, temp, uri)
                }

                else -> saveToMediaStore(context, "$baseName.$extension", mimeType, title, artist) { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                        ?: error("Could not open $uri")
                }
            }
        } finally {
            temp.delete()
        }
    }

    private fun copyFromCache(cache: Cache, mediaId: String, target: File) {
        val source = CacheDataSource(cache, null)
        val spec = DataSpec.Builder()
            .setUri(Uri.parse("https://youtube.com/watch?v=$mediaId"))
            .setKey(mediaId)
            .build()
        source.open(spec)
        try {
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = source.read(buffer, 0, buffer.size)
                    if (read == C.RESULT_END_OF_INPUT) break
                    out.write(buffer, 0, read)
                }
            }
        } finally {
            source.close()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun remuxToOgg(context: Context, input: File, output: Uri) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(input.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("No audio track")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)

            context.contentResolver.openFileDescriptor(output, "rw")?.use { fd ->
                val muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                try {
                    val outTrack = muxer.addTrack(format)
                    muxer.start()
                    val capacity = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                        format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024) else 256 * 1024
                    val buffer = ByteBuffer.allocate(capacity)
                    val info = MediaCodec.BufferInfo()
                    while (true) {
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        info.set(0, size, extractor.sampleTime, extractor.sampleFlags.toCodecFlags())
                        muxer.writeSampleData(outTrack, buffer, info)
                        extractor.advance()
                    }
                    muxer.stop()
                } finally {
                    muxer.release()
                }
            } ?: error("Could not open $output")
        } finally {
            extractor.release()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(
        context: Context,
        displayName: String,
        mimeType: String,
        title: String,
        artist: String?,
        write: (Uri) -> Unit
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$FOLDER")
            put(MediaStore.MediaColumns.TITLE, title)
            artist?.let { put(MediaStore.Audio.AudioColumns.ARTIST, it) }
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: error("Could not create $displayName")
        try {
            write(uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    @Suppress("DEPRECATION")
    private fun saveToMusicFolder(
        context: Context,
        baseName: String,
        extension: String,
        mimeType: String,
        copy: (OutputStream) -> Unit
    ): Uri {
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
        if (!folder.exists()) folder.mkdirs()
        var file = File(folder, "$baseName.$extension")
        var n = 1
        while (file.exists()) file = File(folder, "$baseName (${n++}).$extension")
        try {
            file.outputStream().use(copy)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mimeType), null)
        return Uri.fromFile(file)
    }

    private fun mainToast(context: Context, message: String) =
        Handler(Looper.getMainLooper()).post { context.applicationContext.toast(message) }
}

/** MediaExtractor sample flags -> the flags MediaMuxer expects for the same sample. */
private fun Int.toCodecFlags(): Int =
    (if (this and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)

/** The container YouTube sent: WebM (Opus) or MP4 (AAC). Judged from the file's first bytes. */
internal fun audioType(head: ByteArray, length: Int): Pair<String, String> = when {
    length >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
        head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> "webm" to "audio/webm"
    length >= 8 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp" -> "m4a" to "audio/mp4"
    else -> "m4a" to "audio/mp4"
}

internal fun String.safeFileName(): String =
    replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').take(120).ifBlank { "musica" }

private tailrec fun Context.activityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activityOrNull()
    else -> null
}
