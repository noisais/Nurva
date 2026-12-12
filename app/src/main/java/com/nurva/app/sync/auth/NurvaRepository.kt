package com.nurva.app.sync.auth

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import com.nurva.app.BuildConfig
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.enums.WallpaperTarget
import com.nurva.app.sync.db.SyncDeviceEntity
import com.nurva.app.sync.db.SyncGroupEntity
import com.nurva.app.sync.db.SyncGroupMemberEntity
import com.nurva.app.sync.db.MosaicTileAssignmentEntity
import com.nurva.app.sync.db.SyncOutboxEntity
import com.nurva.app.sync.db.NurvaUploadJobEntity
import com.nurva.app.sync.db.SyncScheduleEntity
import com.nurva.app.sync.db.SyncThemeEntity
import com.nurva.app.sync.db.SyncThemeItemEntity
import com.nurva.app.sync.db.SyncWallpaperRevisionEntity
import com.nurva.app.sync.mosaic.MosaicDevicePlacement
import com.nurva.app.sync.mosaic.MosaicGeometry
import com.nurva.app.sync.security.DeviceCredentialStore
import com.nurva.app.sync.work.SyncRetryPolicy
import com.nurva.app.util.WallpaperHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class CreatedNurvaInvite(val id: String, val link: String)
data class NurvaInvite(
    val id: String,
    val role: String,
    val expiresAt: Instant,
    val maxUses: Int,
    val uses: Int,
    val revokedAt: Instant?,
    val createdAt: Instant
)

/** Small, password-auth + RPC client. It never embeds or accepts a Supabase secret/service-role key. */
class NurvaRepository(context: Context) {
    private val appContext = context.applicationContext
    private val sessionStore = SecureSessionStore(appContext)
    private val deviceCredentials = DeviceCredentialStore(appContext)
    private val localIndex = LocalDeviceIndex(appContext)
    private val scheduledThemeState = appContext.getSharedPreferences("nurva_scheduled_theme_state", Context.MODE_PRIVATE)
    private val dao = DatabaseHolder.Database.nurvaSyncDao()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private val baseUrl = BuildConfig.NURVA_SUPABASE_URL.trim().trimEnd('/')
    private val publishableKey = BuildConfig.NURVA_SUPABASE_PUBLISHABLE_KEY.trim()
    private var pendingRecoverySession: AuthSession? = null

    fun isConfigured(): Boolean =
        baseUrl.startsWith("https://") && publishableKey.startsWith("sb_publishable_")

    fun currentSession(): AuthSession? = sessionStore.load()
    fun localGroupIds(userId: String): Set<String> = localIndex.groupIds(userId)

    fun signUp(email: String, password: String): AuthSession? {
        requireConfiguration()
        require(email.isNotBlank() && password.length >= 8) { "Enter a valid email and a password with at least 8 characters." }
        val response = requestJson(
            path = "/auth/v1/signup",
            body = JSONObject().put("email", email.trim()).put("password", password),
            bearer = null
        )
        return adoptSession(response)
    }

    fun signIn(email: String, password: String): AuthSession {
        requireConfiguration()
        require(email.isNotBlank() && password.isNotBlank()) { "Enter your email and password." }
        val response = requestJson(
            path = "/auth/v1/token?grant_type=password",
            body = JSONObject().put("email", email.trim()).put("password", password),
            bearer = null
        )
        return adoptSession(response) ?: error("No session was returned. Confirm your email, then sign in again.")
    }

    fun requestPasswordRecovery(email: String) {
        requireConfiguration()
        val normalizedEmail = email.trim()
        require(normalizedEmail.isNotBlank()) { "Enter the email address for your Nurva account." }
        requestText(
            path = "/auth/v1/recover",
            body = JSONObject().put("email", normalizedEmail),
            bearer = null
        )
    }

    fun completePasswordRecovery(email: String, code: String, newPassword: String) {
        requireConfiguration()
        val normalizedEmail = email.trim()
        val normalizedCode = code.trim()
        require(normalizedEmail.isNotBlank()) { "Enter the email address for your Nurva account." }
        require(normalizedCode.isNotBlank()) { "Enter the recovery code from your email." }
        require(newPassword.length >= 8) { "Choose a password with at least 8 characters." }
        val pendingSession = pendingRecoverySession
        if (pendingSession != null) {
            require(pendingSession.email.equals(normalizedEmail, ignoreCase = true)) {
                "The recovery code belongs to a different email address."
            }
        }
        val recoverySession = pendingSession
            ?: sessionStore.load()
                ?.takeIf { it.email.equals(normalizedEmail, ignoreCase = true) }
                ?.let { validSession() }
            ?: run {
                val response = requestJson(
                    path = "/auth/v1/verify",
                    body = JSONObject()
                        .put("email", normalizedEmail)
                        .put("token", normalizedCode)
                        .put("type", "recovery"),
                    bearer = null
                )
                (adoptSession(response) ?: error("The recovery code has expired. Request a new one."))
                    .also { pendingRecoverySession = it }
            }
        requestPutText(
            path = "/auth/v1/user",
            body = JSONObject().put("password", newPassword),
            bearer = recoverySession.accessToken
        )
        sessionStore.clear()
        pendingRecoverySession = null
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        require(currentPassword.isNotBlank()) { "Enter your current password." }
        require(newPassword.length >= 8) { "Choose a new password with at least 8 characters." }
        val email = validSession().email
        val session = signIn(email, currentPassword)
        requestPutText(
            path = "/auth/v1/user",
            body = JSONObject().put("password", newPassword),
            bearer = session.accessToken
        )
    }

    fun registerPushDevice(groupId: String, provider: String, token: String) {
        require(provider in setOf("fcm", "apns", "other")) { "Choose a supported push provider." }
        require(token.trim().length >= 20) { "The push token is invalid." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val registered = rpc(
            "nurva_register_push_device",
            JSONObject()
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_provider", provider)
                .put("p_token", token.trim()),
            session
        ).trim().toBoolean()
        check(registered) { "The push registration was not saved." }
    }

    fun unregisterPushDevice(groupId: String, provider: String) {
        require(provider in setOf("fcm", "apns", "other")) { "Choose a supported push provider." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        rpc(
            "nurva_unregister_push_device",
            JSONObject()
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_provider", provider),
            session
        )
    }

    fun signOut() {
        val session = sessionStore.load()
        try {
            if (session != null && isConfigured()) {
                requestText("/auth/v1/logout", JSONObject(), session.accessToken)
            }
        } finally {
            sessionStore.clear()
            pendingRecoverySession = null
        }
    }

    suspend fun createGroup(name: String): String {
        require(name.trim().length in 1..60) { "Group names must be 1–60 characters." }
        val session = validSession()
        val identity = deviceCredentials.createIdentity()
        val deviceName = deviceName()
        val groupId = try {
            val raw = rpc(
                "nurva_create_group",
                JSONObject()
                    .put("p_name", name.trim())
                    .put("p_device", identity.deviceId)
                    .put("p_secret", identity.secret)
                    .put("p_device_name", deviceName),
                session
            )
            raw.trim().removeSurrounding("\"").also {
                require(UUID_PATTERN.matches(it)) { "The server returned an invalid group ID." }
            }
        } catch (error: Exception) {
            deviceCredentials.deleteIdentity(identity.deviceId)
            throw error
        }
        localIndex.remember(session.userId, groupId, identity.deviceId)
        // The group creation is already committed. A second read may fail if connectivity drops.
        runCatching { refreshGroup(groupId) }.onFailure {
            val now = System.currentTimeMillis()
            dao.upsertGroup(
                SyncGroupEntity(
                    groupId = groupId,
                    displayName = name.trim(),
                    ownerUserId = session.userId,
                    currentRevision = 0L,
                    currentThemeId = null,
                    currentAssetPath = null,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        return groupId
    }

    suspend fun joinGroup(inviteToken: String): String {
        val token = inviteToken.trim().let { value ->
            if (value.startsWith("nurva://")) Uri.parse(value).getQueryParameter("token") ?: value else value
        }
        require(token.length in 32..256) { "Paste a valid Nurva invite link or token." }
        val session = validSession()
        val identity = deviceCredentials.createIdentity()
        val groupId = try {
            val raw = rpc(
                "nurva_join_with_invite",
                JSONObject()
                    .put("p_token", token)
                    .put("p_device", identity.deviceId)
                    .put("p_secret", identity.secret)
                    .put("p_name", deviceName())
                    .put("p_target", "lock")
                    .put("p_mode", "manual"),
                session
            )
            val row = JSONArray(raw).optJSONObject(0) ?: error("The server did not return the joined group.")
            row.getString("group_id").also {
                require(UUID_PATTERN.matches(it)) { "The server returned an invalid group ID." }
            }
        } catch (error: Exception) {
            deviceCredentials.deleteIdentity(identity.deviceId)
            throw error
        }
        localIndex.remember(session.userId, groupId, identity.deviceId)
        // The join already succeeded remotely; preserve the device registration if the follow-up read drops.
        runCatching { refreshGroup(groupId) }.onFailure {
            val now = System.currentTimeMillis()
            dao.upsertGroup(
                SyncGroupEntity(
                    groupId = groupId,
                    displayName = "Joined group · refresh needed",
                    ownerUserId = "",
                    currentRevision = 0L,
                    currentThemeId = null,
                    currentAssetPath = null,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        return groupId
    }

    fun createInvite(groupId: String, role: String): CreatedNurvaInvite {
        require(role == "editor" || role == "viewer") { "Choose editor or viewer access." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val expiresAt = Instant.now().plus(Duration.ofDays(7)).toString()
        val raw = rpc(
            "nurva_create_invite",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_role", role)
                .put("p_expires", expiresAt)
                .put("p_uses", 10),
            session
        )
        val invite = JSONArray(raw).optJSONObject(0) ?: error("The server did not return an invitation.")
        val token = invite.getString("invite_token")
        val link = Uri.Builder()
            .scheme("nurva")
            .authority("join")
            .appendQueryParameter("token", token)
            .build().toString()
        return CreatedNurvaInvite(invite.getString("invite_id"), link)
    }

    fun revokeInvite(groupId: String, inviteId: String) {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val revoked = rpc(
            "nurva_revoke_invite",
            JSONObject()
                .put("p_group", groupId)
                .put("p_invite", inviteId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        ).trim().toBoolean()
        check(revoked) { "This invitation is already used, expired, or revoked." }
    }

    fun listInvites(groupId: String): List<NurvaInvite> {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val raw = rpc(
            "nurva_list_invites",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        val rows = JSONArray(raw)
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val expiresAt = runCatching { Instant.parse(row.getString("expires_at")) }.getOrNull()
                ?: return@mapNotNull null
            val createdAt = runCatching { Instant.parse(row.getString("created_at")) }.getOrElse { Instant.EPOCH }
            val revokedText = row.optString("revoked_at").takeIf { it.isNotBlank() && it != "null" }
            NurvaInvite(
                id = row.getString("invite_id"),
                role = row.getString("role"),
                expiresAt = expiresAt,
                maxUses = row.optInt("max_uses", 1),
                uses = row.optInt("uses", 0),
                revokedAt = revokedText?.let { runCatching { Instant.parse(it) }.getOrNull() },
                createdAt = createdAt
            )
        }
    }

    suspend fun refreshGroups() {
        val session = validSession()
        localIndex.groupIds(session.userId).forEach { groupId ->
            refreshGroup(groupId)
        }
    }

    suspend fun refreshGroup(groupId: String) {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val stateText = rpc(
            "nurva_get_sync_state",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        persistSnapshot(groupId, JSONObject(stateText))
        refreshWallpaperHistory(groupId)
    }

    suspend fun refreshWallpaperHistory(groupId: String) {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val raw = rpc(
            "nurva_list_wallpaper_revisions",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        val rows = JSONArray(raw)
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val revisionId = row.optString("revision_id").takeIf { it.isNotBlank() } ?: continue
            val previous = dao.getRevision(groupId, revisionId)
            dao.upsertRevision(
                SyncWallpaperRevisionEntity(
                    revisionId = revisionId,
                    groupId = groupId,
                    revision = row.getLong("revision"),
                    createdByUserId = "",
                    storagePath = row.getString("storage_path"),
                    localFilePath = previous?.localFilePath,
                    sha256 = row.getString("sha256"),
                    mimeType = row.getString("mime_type"),
                    byteSize = row.getLong("byte_size"),
                    imageWidth = row.getInt("image_width"),
                    imageHeight = row.getInt("image_height"),
                    createdAt = runCatching { Instant.parse(row.getString("created_at")).toEpochMilli() }
                        .getOrDefault(System.currentTimeMillis()),
                    localState = previous?.localState ?: "pending_download"
                )
            )
        }
    }

    /**
     * Uploads an image through a short-lived signed Storage capability, then asks the
     * publish Edge Function to verify its actual bytes and create the next group revision.
     */
    suspend fun enqueueWallpaperUpload(
        groupId: String,
        imageUri: Uri,
        title: String? = null,
        mosaic: Boolean = false,
        mosaicDeviceOrder: List<String>? = null
    ): String {
        val session = validSession()
        val mimeType = imageMimeType(imageUri)
        val jobId = UUID.randomUUID().toString()
        val stagingDirectory = File(appContext.noBackupFilesDir, "nurva-upload-jobs")
        check(stagingDirectory.isDirectory || stagingDirectory.mkdirs()) { "Could not prepare private upload storage." }
        val stagedFile = File(stagingDirectory, "$jobId.img")
        try {
            copyImageToFile(imageUri, stagedFile)
            validateWallpaperFile(stagedFile)
            val now = System.currentTimeMillis()
            dao.upsertUploadJob(
                NurvaUploadJobEntity(
                    jobId = jobId,
                    groupId = groupId,
                    userId = session.userId,
                    stagedFilePath = stagedFile.absolutePath,
                    mimeType = mimeType,
                    title = title?.trim()?.take(120),
                    mosaic = mosaic,
                    mosaicDeviceOrderJson = mosaicDeviceOrder?.let { JSONArray(it).toString() },
                    status = UPLOAD_PENDING,
                    progress = 0f,
                    attempts = 0,
                    lastError = null,
                    createdAt = now,
                    updatedAt = now
                )
            )
            return jobId
        } catch (error: Exception) {
            stagedFile.delete()
            throw error
        }
    }

    suspend fun enqueueWallpaperRestore(groupId: String, revisionId: String): String {
        val session = validSession()
        val revision = dao.getRevision(groupId, revisionId)
            ?: error("That wallpaper revision is not available. Refresh wallpaper history and retry.")
        val source = downloadRevisionFile(groupId, revision)
        val tiles = dao.getMosaicTiles(groupId, revision.revision)
        val deviceOrder = tiles.sortedBy { it.tileIndex }.map { it.deviceId }
        val jobId = UUID.randomUUID().toString()
        val directory = File(appContext.noBackupFilesDir, "nurva-upload-jobs")
        check(directory.isDirectory || directory.mkdirs()) { "Could not prepare private upload storage." }
        val staged = File(directory, "$jobId.img")
        try {
            check(source.copyTo(staged, overwrite = false).length() == revision.byteSize) {
                "The historical wallpaper could not be staged for restore."
            }
            val now = System.currentTimeMillis()
            dao.upsertUploadJob(
                NurvaUploadJobEntity(
                    jobId = jobId,
                    groupId = groupId,
                    userId = session.userId,
                    stagedFilePath = staged.absolutePath,
                    mimeType = revision.mimeType,
                    title = "Restored from revision ${revision.revision}",
                    mosaic = tiles.isNotEmpty(),
                    mosaicDeviceOrderJson = deviceOrder.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() },
                    status = UPLOAD_PENDING,
                    progress = 0f,
                    attempts = 0,
                    lastError = null,
                    createdAt = now,
                    updatedAt = now
                )
            )
            return jobId
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
    }

    suspend fun processWallpaperUpload(jobId: String, onProgress: suspend (Float) -> Unit = {}): Long {
        val job = dao.getUploadJob(jobId) ?: error("This wallpaper upload no longer exists.")
        check(job.status != UPLOAD_CANCELLED) { "This wallpaper upload was cancelled." }
        val stagedFile = File(job.stagedFilePath)
        try {
            check(validSession().userId == job.userId) { "Sign in to the account that started this upload to resume it." }
            check(stagedFile.isFile) { "The saved wallpaper file is missing. Select it again to restart the upload." }
            val orderJson = job.mosaicDeviceOrderJson?.let(::JSONArray)
            val deviceOrder = orderJson?.let { array -> (0 until array.length()).map(array::getString) }
            updateUploadJob(job.copy(status = UPLOAD_UPLOADING, attempts = job.attempts + 1, lastError = null))
            val revision = publishWallpaperFile(job, stagedFile, deviceOrder) { progress ->
                onProgress(progress)
                updateUploadJob(job.copy(status = UPLOAD_UPLOADING, progress = progress, attempts = job.attempts + 1))
            }
            dao.deleteUploadJob(jobId)
            stagedFile.delete()
            return revision
        } catch (error: CancellationException) {
            val latest = dao.getUploadJob(jobId)
            if (latest?.status == UPLOAD_CANCELLED) {
                stagedFile.delete()
                dao.deleteUploadJob(jobId)
            } else if (latest != null) {
                updateUploadJob(latest.copy(status = UPLOAD_PENDING, lastError = "Upload paused; it will resume when work restarts."))
            }
            throw error
        } catch (error: Exception) {
            val latest = dao.getUploadJob(jobId)
            if (latest?.status != UPLOAD_CANCELLED && latest != null) {
                updateUploadJob(
                    latest.copy(
                        status = UPLOAD_RETRYING,
                        lastError = error.message?.take(180) ?: "Upload failed; retrying."
                    )
                )
            }
            throw error
        }
    }

    suspend fun cancelWallpaperUpload(jobId: String) {
        val job = dao.getUploadJob(jobId) ?: return
        updateUploadJob(job.copy(status = UPLOAD_CANCELLED, lastError = null))
        File(job.stagedFilePath).delete()
        dao.deleteUploadJob(jobId)
    }

    suspend fun retryWallpaperUpload(jobId: String) {
        val job = dao.getUploadJob(jobId) ?: error("This wallpaper upload no longer exists.")
        check(File(job.stagedFilePath).isFile) { "The saved wallpaper file is missing. Select it again to restart the upload." }
        updateUploadJob(job.copy(status = UPLOAD_PENDING, progress = 0f, lastError = null, updatedAt = System.currentTimeMillis()))
    }

    private suspend fun publishWallpaperFile(
        job: NurvaUploadJobEntity,
        imageFile: File,
        mosaicDeviceOrder: List<String>?,
        onProgress: suspend (Float) -> Unit
    ): Long {
        val session = validSession()
        val identity = localIdentity(session.userId, job.groupId)
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.absolutePath, dimensions)
        check(
            dimensions.outWidth in 1..30_000 && dimensions.outHeight in 1..30_000 &&
                dimensions.outWidth.toLong() * dimensions.outHeight <= MAX_IMAGE_PIXELS
        ) { "This image is too large. Nurva allows up to 60 million pixels." }

        val mosaicTiles = if (job.mosaic) {
            buildMosaicTiles(
                groupId = job.groupId,
                requestedDeviceOrder = mosaicDeviceOrder,
                sourceWidth = dimensions.outWidth,
                sourceHeight = dimensions.outHeight,
            )
        } else null
        val assetId = UUID.randomUUID().toString()
        val signedUpload = requestJson(
            "/functions/v1/sign-wallpaper-upload",
            JSONObject()
                .put("groupId", job.groupId)
                .put("deviceId", identity.deviceId)
                .put("deviceSecret", identity.secret)
                .put("assetId", assetId)
                .put("mimeType", job.mimeType),
            session.accessToken
        )
        val uploadUrl = requireTrustedStorageUrl(signedUpload.getString("signedUrl"))
        check(signedUpload.optString("token").isNotBlank()) { "The server returned an invalid upload authorization." }

        onProgress(0.15f)
        val uploadRequest = Request.Builder()
            .url(uploadUrl)
            .put(imageFile.asRequestBody(job.mimeType.toMediaType()))
            .header("apikey", publishableKey)
            .header("Content-Type", job.mimeType)
            .header("cache-control", "max-age=3600")
            .header("x-upsert", "false")
            .build()
        onProgress(0.55f)
        executeCancellable(uploadRequest).use { response ->
            check(response.isSuccessful) { "Wallpaper upload failed (HTTP ${response.code})." }
        }
        onProgress(0.90f)

        val publishBody = JSONObject()
            .put("groupId", job.groupId)
            .put("deviceId", identity.deviceId)
            .put("deviceSecret", identity.secret)
            .put("assetId", assetId)
            .put("mimeType", job.mimeType)
            .put("title", job.title)
        if (mosaicTiles != null) publishBody.put("mosaicTiles", mosaicTiles)
        val published = requestJson("/functions/v1/publish-wallpaper", publishBody, session.accessToken)
        runCatching { refreshGroup(job.groupId) }
        val revision = maxOf(published.optLong("revision", 0L), dao.getGroup(job.groupId)?.currentRevision ?: 0L)
        check(revision > 0L) { "Wallpaper was published, but its revision could not be confirmed. Refresh the group." }
        onProgress(1f)
        return revision
    }

    private fun validateWallpaperFile(file: File) {
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, dimensions)
        check(
            dimensions.outWidth in 1..30_000 && dimensions.outHeight in 1..30_000 &&
                dimensions.outWidth.toLong() * dimensions.outHeight <= MAX_IMAGE_PIXELS
        ) { "This image is too large. Nurva allows up to 60 million pixels." }
    }

    private suspend fun executeCancellable(request: Request): okhttp3.Response =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    if (continuation.isActive) continuation.resume(response) else response.close()
                }
            })
        }

    private suspend fun updateUploadJob(job: NurvaUploadJobEntity) {
        dao.updateUploadJobIfActive(
            jobId = job.jobId,
            status = job.status,
            progress = job.progress,
            attempts = job.attempts,
            lastError = job.lastError,
            updatedAt = System.currentTimeMillis()
        )
    }

    /** Downloads the group's latest private revision and verifies its SHA-256 before saving. */
    suspend fun downloadCurrentWallpaper(groupId: String): File {
        refreshGroup(groupId)
        val group = dao.getGroup(groupId) ?: error("Group information is not available.")
        check(group.currentRevision > 0L) { "This group has not published a wallpaper yet." }
        val revision = dao.getLatestRevision(groupId)
            ?.takeIf { it.revision == group.currentRevision }
            ?: error("Wallpaper metadata is not available. Refresh the group and try again.")

        return downloadRevisionFile(groupId, revision)
    }

    private suspend fun downloadRevisionFile(groupId: String, revision: SyncWallpaperRevisionEntity): File {
        val extension = when (revision.mimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> error("The group wallpaper has an unsupported image type.")
        }
        val directory = File(appContext.noBackupFilesDir, "nurva-wallpapers/$groupId")
        check(directory.isDirectory || directory.mkdirs()) { "Could not create private wallpaper storage." }
        val destination = File(directory, "revision-${revision.revision}.$extension")

        if (destination.isFile && destination.length() == revision.byteSize &&
            sha256File(destination).equals(revision.sha256, ignoreCase = true)
        ) {
            dao.updateRevisionLocalState(revision.revisionId, "ready", destination.absolutePath)
            return destination
        }

        dao.updateRevisionLocalState(
            revision.revisionId,
            "downloading",
            destination.takeIf { it.isFile }?.absolutePath
        )
        var temporaryFile: File? = null
        try {
            val session = validSession()
            val identity = localIdentity(session.userId, groupId)
            val downloadInfo = requestJson(
                "/functions/v1/sign-wallpaper-download",
                JSONObject()
                    .put("groupId", groupId)
                    .put("deviceId", identity.deviceId)
                    .put("deviceSecret", identity.secret)
                    .put("revision", revision.revision),
                session.accessToken
            )
            check(downloadInfo.optLong("revision") == revision.revision) {
                "The server returned a different wallpaper revision."
            }
            check(downloadInfo.optString("sha256").equals(revision.sha256, ignoreCase = true)) {
                "The server wallpaper checksum does not match the group metadata."
            }
            val downloadUrl = requireTrustedStorageUrl(downloadInfo.getString("url"))
            val downloadTemp = File.createTempFile("nurva-download-", ".part", directory)
            temporaryFile = downloadTemp
            val request = Request.Builder().url(downloadUrl).get().build()
            executeCancellable(request).use { response ->
                check(response.isSuccessful) { "Wallpaper download failed (HTTP ${response.code})." }
                val input = response.body?.byteStream()
                    ?: error("The wallpaper download returned an empty response.")
                val digest = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L
                input.use { source ->
                    FileOutputStream(downloadTemp).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            totalBytes += count
                            check(totalBytes <= MAX_WALLPAPER_BYTES) {
                                "Downloaded wallpaper exceeds Nurva's 50 MiB limit."
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(totalBytes == revision.byteSize) {
                    "Downloaded wallpaper size does not match the published revision."
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                check(actualHash.equals(revision.sha256, ignoreCase = true)) {
                    "Wallpaper verification failed. The downloaded image was not saved."
                }
            }

            if (destination.exists()) check(destination.delete()) { "Could not replace the cached wallpaper." }
            check(downloadTemp.renameTo(destination)) { "Could not save the downloaded wallpaper." }
            dao.updateRevisionLocalState(revision.revisionId, "ready", destination.absolutePath)
            return destination
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            dao.updateRevisionLocalState(
                revision.revisionId,
                "download_failed",
                destination.takeIf { it.isFile }?.absolutePath
            )
            throw error
        } finally {
            temporaryFile?.delete()
        }
    }

    /** Save this device's target screens and whether new wallpapers need approval. */
    suspend fun updateDevicePreferences(groupId: String, target: String, mode: String) {
        require(target in setOf("lock", "home", "both")) { "Choose lock screen, home screen or both." }
        require(mode in setOf("auto", "manual")) { "Choose automatic apply or manual approval." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        rpc(
            "nurva_update_device_preferences",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_target", target)
                .put("p_mode", mode),
            session
        )
        refreshGroup(groupId)
    }

    /**
     * Poll every joined group, persist an apply operation locally, and process due automatic
     * operations. WorkManager requires a network connection and retries this worker on failure.
     */
    suspend fun syncAndApplyAvailableWallpapers() {
        val session = currentSession() ?: return
        val groupIds = localIndex.groupIds(session.userId)
        var firstFailure: Exception? = null
        fun retainFailure(error: Exception) {
            if (firstFailure == null) firstFailure = error else firstFailure?.addSuppressed(error)
        }

        for (groupId in groupIds) {
            try {
                processDueThemeSchedules(groupId)
                refreshGroup(groupId)
                val deviceId = localIndex.deviceId(session.userId, groupId) ?: continue
                val device = dao.getDevice(deviceId) ?: continue
                val group = dao.getGroup(groupId) ?: continue
                val revision = dao.getLatestRevision(groupId)
                    ?.takeIf { it.revision == group.currentRevision }
                    ?: continue
                if (revision.revision <= device.lastAppliedRevision) continue

                val operationId = wallpaperApplyOperationId(groupId, revision.revision)
                val existing = dao.getOperation(operationId)
                val nextAttempt = if (device.applyMode == "auto") System.currentTimeMillis() else Long.MAX_VALUE
                if (existing == null) {
                    dao.enqueue(
                        SyncOutboxEntity(
                            operationId = operationId,
                            groupId = groupId,
                            operationType = "apply_wallpaper",
                            payloadJson = JSONObject()
                                .put("groupId", groupId)
                                .put("revision", revision.revision)
                                .toString(),
                            createdAt = System.currentTimeMillis(),
                            attempts = 0,
                            nextAttemptAt = nextAttempt,
                            lastError = if (device.applyMode == "manual") "Waiting for approval" else null
                        )
                    )
                } else if (device.applyMode == "manual" && existing.nextAttemptAt != Long.MAX_VALUE) {
                    dao.scheduleOperation(operationId, Long.MAX_VALUE, "Waiting for approval")
                } else if (device.applyMode == "auto" && existing.nextAttemptAt == Long.MAX_VALUE) {
                    dao.scheduleOperation(operationId, System.currentTimeMillis(), null)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                retainFailure(error)
            }
        }
        try {
            processQueuedWallpaperApplications()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            retainFailure(error)
        }
        for (groupId in groupIds) {
            try {
                applyActiveSharedThemeIfNeeded(groupId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                retainFailure(error)
            }
        }
        firstFailure?.let { throw it }
    }

    /** Explicit user approval uses the same verified download/apply path as automatic sync. */
    suspend fun applyLatestWallpaper(groupId: String): Long {
        refreshGroup(groupId)
        val session = validSession()
        val deviceId = localIndex.deviceId(session.userId, groupId)
            ?: error("This device is not registered in that group.")
        var device = dao.getDevice(deviceId)
            ?: error("This device's settings are not available. Refresh the group.")
        val group = dao.getGroup(groupId)
            ?: error("Group information is not available.")
        check(group.currentRevision > 0L) { "This group has not published a wallpaper yet." }
        if (device.lastAppliedRevision >= group.currentRevision) {
            dao.completeOperation(wallpaperApplyOperationId(groupId, group.currentRevision))
            return group.currentRevision
        }

        // This call refreshes the server state again and returns the exact revision file.
        val file = downloadCurrentWallpaper(groupId)
        val downloadedRevision = file.nameWithoutExtension
            .removePrefix("revision-")
            .toLongOrNull()
            ?: error("The downloaded wallpaper revision could not be identified.")
        device = dao.getDevice(deviceId)
            ?: error("This device's settings are not available.")
        if (downloadedRevision > device.lastAppliedRevision) {
            val target = when (device.wallpaperTarget) {
                "home" -> WallpaperTarget.HOME
                "both" -> WallpaperTarget.BOTH
                else -> WallpaperTarget.LOCK
            }
            val mosaicTile = dao.getMosaicTiles(groupId, downloadedRevision)
                .firstOrNull { it.deviceId == deviceId }
            if (mosaicTile == null) {
                WallpaperHelper.setWallpaperFromFile(appContext, file, target)
            } else {
                WallpaperHelper.setWallpaperFromMosaicFile(
                    appContext, file,
                    mosaicTile.cropLeft, mosaicTile.cropTop,
                    mosaicTile.cropRight, mosaicTile.cropBottom, target
                )
            }
            rpc(
                "nurva_mark_revision_applied",
                JSONObject()
                    .put("p_group", groupId)
                    .put("p_device", deviceId)
                    .put("p_secret", localIdentity(session.userId, groupId).secret)
                    .put("p_revision", downloadedRevision),
                validSession()
            )
            dao.markRevisionApplied(deviceId, downloadedRevision)
        }
        dao.completeOperation(wallpaperApplyOperationId(groupId, downloadedRevision))
        return downloadedRevision
    }

    suspend fun applyRevisionWallpaper(groupId: String, revisionId: String): Long {
        val session = validSession()
        val deviceId = localIdentity(session.userId, groupId).deviceId
        val revision = dao.getRevision(groupId, revisionId)
            ?: error("That wallpaper revision is not available on this device. Refresh the group.")
        val file = downloadRevisionFile(groupId, revision)
        val device = dao.getDevice(deviceId)
            ?: error("This device's settings are not available.")
        val target = when (device.wallpaperTarget) {
            "home" -> WallpaperTarget.HOME
            "both" -> WallpaperTarget.BOTH
            else -> WallpaperTarget.LOCK
        }
        val mosaicTile = dao.getMosaicTiles(groupId, revision.revision)
            .firstOrNull { it.deviceId == deviceId }
        if (mosaicTile == null) {
            WallpaperHelper.setWallpaperFromFile(appContext, file, target)
        } else {
            WallpaperHelper.setWallpaperFromMosaicFile(
                appContext,
                file,
                mosaicTile.cropLeft,
                mosaicTile.cropTop,
                mosaicTile.cropRight,
                mosaicTile.cropBottom,
                target
            )
        }
        // Historical apply is local-only. It must not move the server acknowledgement
        // backwards or change the group's authoritative current revision.
        return revision.revision
    }

    private suspend fun processQueuedWallpaperApplications() {
        val due = dao.getDueOperations(System.currentTimeMillis())
        var firstFailure: Exception? = null
        for (operation in due) {
            if (operation.operationType != "apply_wallpaper") continue
            val groupId = runCatching { JSONObject(operation.payloadJson).getString("groupId") }.getOrNull()
            if (groupId.isNullOrBlank()) {
                dao.completeOperation(operation.operationId)
                continue
            }
            val session = currentSession() ?: return
            val deviceId = localIndex.deviceId(session.userId, groupId)
            if (deviceId == null) {
                dao.completeOperation(operation.operationId)
                continue
            }
            val device = dao.getDevice(deviceId) ?: continue
            if (device.applyMode != "auto") {
                dao.scheduleOperation(operation.operationId, Long.MAX_VALUE, "Waiting for approval")
                continue
            }
            try {
                applyLatestWallpaper(groupId)
                dao.completeOperation(operation.operationId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Persist per-operation backoff so another worker or an immediate sync
                // cannot bypass this operation's retry schedule.
                val failedAt = System.currentTimeMillis()
                val nextAttemptAt = SyncRetryPolicy.nextAttemptAtMillis(
                    nowMillis = failedAt,
                    attemptsAlreadyMade = operation.attempts
                )
                dao.recordRetry(
                    operation.operationId,
                    nextAttemptAt,
                    error.message?.take(500)
                )
                if (firstFailure == null) firstFailure = error else firstFailure?.addSuppressed(error)
            }
        }
        firstFailure?.let { throw it }
    }

    private fun wallpaperApplyOperationId(groupId: String, revision: Long): String =
        "wallpaper_apply:$groupId:$revision"

    private suspend fun clearLocalGroupData(userId: String, groupId: String, deviceId: String?) {
        require(UUID_PATTERN.matches(groupId) && (deviceId == null || UUID_PATTERN.matches(deviceId))) {
            "Local group registration is invalid and could not be removed."
        }
        dao.deleteGroupData(groupId)
        val wallpaperDirectory = File(appContext.noBackupFilesDir, "nurva-wallpapers/$groupId")
        check(!wallpaperDirectory.exists() || wallpaperDirectory.deleteRecursively()) {
            "The group was deleted, but local wallpaper files could not be removed."
        }
        check(scheduledThemeState.edit().remove(appliedThemeKey(userId, groupId)).commit()) {
            "The group was deleted, but local schedule state could not be cleared."
        }
        if (deviceId != null) {
            check(deviceCredentials.deleteIdentity(deviceId)) {
                "The group was deleted, but this device's local group credential could not be removed."
            }
        }
        check(localIndex.forgetGroup(userId, groupId)) {
            "The group was deleted, but its local device index could not be cleared."
        }
    }

    private suspend fun buildMosaicTiles(
        groupId: String,
        requestedDeviceOrder: List<String>?,
        sourceWidth: Int,
        sourceHeight: Int,
    ): JSONArray {
        val devices = orderMosaicDevices(dao.getActiveDevices(groupId), requestedDeviceOrder)
        val metrics = appContext.resources.displayMetrics
        val outputWidth = metrics.widthPixels.coerceIn(1, 10_000)
        val outputHeight = metrics.heightPixels.coerceIn(1, 10_000)
        val tiles = MosaicGeometry.planTiles(
            rows = 1,
            columns = devices.size,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            devices = devices.mapIndexed { index, device ->
                MosaicDevicePlacement(
                    deviceId = device.deviceId,
                    row = 0,
                    column = index,
                    outputWidth = outputWidth,
                    outputHeight = outputHeight,
                )
            },
        )
        return JSONArray().apply {
            tiles.forEach { tile ->
                put(
                    JSONObject()
                        .put("deviceId", tile.deviceId)
                        .put("tileIndex", tile.tileIndex)
                        .put("rowIndex", tile.rowIndex)
                        .put("columnIndex", tile.columnIndex)
                        .put("cropLeft", tile.cropLeft.toDouble())
                        .put("cropTop", tile.cropTop.toDouble())
                        .put("cropRight", tile.cropRight.toDouble())
                        .put("cropBottom", tile.cropBottom.toDouble())
                        .put("outputWidth", tile.outputWidth)
                        .put("outputHeight", tile.outputHeight)
                )
            }
        }
    }

    private fun imageMimeType(uri: Uri): String {
        val providerType = appContext.contentResolver.getType(uri)?.substringBefore(';')?.lowercase()
        if (providerType != null && providerType in SUPPORTED_IMAGE_TYPES) return providerType
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
        return when (extension) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> error("Choose a JPEG, PNG or WebP image.")
        }
    }

    private fun copyImageToFile(uri: Uri, destination: File) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: error("Nurva could not open the selected image.")
        var totalBytes = 0L
        input.use { source ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    totalBytes += count
                    check(totalBytes <= MAX_WALLPAPER_BYTES) { "Choose an image smaller than 50 MiB." }
                    output.write(buffer, 0, count)
                }
            }
        }
        check(totalBytes > 0L) { "The selected image is empty." }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Only HTTPS URLs on this Supabase project's own host are accepted. */
    private fun requireTrustedStorageUrl(raw: String): String {
        val value = raw.trim()
        val resolved = when {
            value.startsWith("https://", ignoreCase = true) -> value
            value.startsWith("/storage/v1/") -> baseUrl + value
            value.startsWith("/object/") -> "$baseUrl/storage/v1$value"
            else -> error("The server returned an invalid Storage URL.")
        }
        val parsed = Uri.parse(resolved)
        val expectedHost = Uri.parse(baseUrl).host
        check(parsed.scheme == "https" && !expectedHost.isNullOrBlank() && parsed.host == expectedHost) {
            "The server returned an untrusted Storage URL."
        }
        return resolved
    }

    suspend fun revokeDevice(groupId: String, targetDeviceId: String): Boolean {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        require(targetDeviceId != identity.deviceId) { "You cannot revoke the device currently being used." }
        val raw = rpc(
            "nurva_revoke_device",
            JSONObject()
                .put("p_group", groupId)
                .put("p_target_device", targetDeviceId)
                .put("p_requester", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        val revoked = raw.trim().equals("true", ignoreCase = true)
        if (revoked) refreshGroup(groupId)
        return revoked
    }

    suspend fun removeMember(groupId: String, targetUserId: String): Boolean {
        val session = validSession()
        require(targetUserId != session.userId) {
            "You cannot remove yourself from the group."
        }
        val identity = localIdentity(session.userId, groupId)
        val raw = rpc(
            "nurva_remove_member",
            JSONObject()
                .put("p_group", groupId)
                .put("p_user", targetUserId)
                .put("p_requester", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        val removed = raw.trim().equals("true", ignoreCase = true)
        if (removed) refreshGroup(groupId)
        return removed
    }

    suspend fun transferGroupOwnership(groupId: String, newOwnerUserId: String) {
        val session = validSession()
        require(newOwnerUserId != session.userId) { "Choose another active group member." }
        val identity = localIdentity(session.userId, groupId)
        val raw = rpc(
            "nurva_transfer_group_ownership",
            JSONObject()
                .put("p_group", groupId)
                .put("p_new_owner", newOwnerUserId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
        check(raw.trim().equals("true", ignoreCase = true)) {
            "The server did not confirm the ownership transfer."
        }
        refreshGroup(groupId)
    }

    suspend fun deleteGroup(groupId: String) {
        require(UUID_PATTERN.matches(groupId)) { "The group ID is invalid." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val result = requestJson(
            "/functions/v1/delete-group",
            JSONObject()
                .put("groupId", groupId)
                .put("deviceId", identity.deviceId)
                .put("deviceSecret", identity.secret),
            session.accessToken
        )
        check(result.optBoolean("deleted")) { "The server did not confirm group deletion." }

        clearLocalGroupData(session.userId, groupId, identity.deviceId)
    }

    suspend fun deleteAccount(currentPassword: String) {
        require(currentPassword.isNotBlank()) { "Enter your current password to delete your account." }
        val current = validSession()
        val authenticatedSession = signIn(current.email, currentPassword)
        val groupIds = localIndex.groupIds(current.userId)
        val result = requestJson(
            "/functions/v1/delete-account",
            JSONObject(),
            authenticatedSession.accessToken
        )
        check(result.optBoolean("deleted")) { "The server did not confirm account deletion." }
        sessionStore.clear()
        pendingRecoverySession = null

        var firstFailure: Exception? = null
        for (groupId in groupIds) {
            try {
                clearLocalGroupData(current.userId, groupId, localIndex.deviceId(current.userId, groupId))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (firstFailure == null) firstFailure = error else firstFailure?.addSuppressed(error)
            }
        }
        firstFailure?.let {
            throw IllegalStateException("Your account was deleted, but some local group data could not be removed.", it)
        }
    }

    fun currentDeviceId(groupId: String): String? {
        val session = sessionStore.load() ?: return null
        return localIndex.deviceId(session.userId, groupId)
    }

    /** Saves 1–100 locally known wallpaper revisions as a shared group theme. */
    suspend fun saveSharedTheme(groupId: String, rawName: String, revisionIds: List<String>): String {
        val name = normalizedSharedThemeName(rawName)
        require(revisionIds.size in 1..100 && revisionIds.distinct().size == revisionIds.size) {
            "Choose between 1 and 100 different wallpaper revisions."
        }
        if (dao.getGroup(groupId) == null) refreshGroup(groupId)
        val revisionsById = dao.getRevisions(groupId).associateBy { it.revisionId }
        val selectedRevisions = revisionIds.map { id ->
            revisionsById[id] ?: error("A selected wallpaper revision is no longer available. Refresh the group and try again.")
        }

        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val themeId = UUID.randomUUID().toString()
        val items = JSONArray().apply {
            selectedRevisions.forEach { revision ->
                put(JSONObject().put("revisionId", revision.revisionId))
            }
        }
        val rawResult = rpc(
            "nurva_save_theme",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_theme", themeId)
                .put("p_name", name)
                .put("p_layout", "shared")
                .put("p_items", items)
                .put("p_activate", true),
            session
        )
        val returnedId = rawResult.trim().removeSurrounding("\"")
        check(returnedId.equals(themeId, ignoreCase = true)) {
            "The server saved the theme but returned an unexpected theme ID. Refresh the group."
        }

        val now = System.currentTimeMillis()
        dao.upsertTheme(
            SyncThemeEntity(
                themeId = themeId,
                groupId = groupId,
                name = name,
                layoutMode = "shared",
                description = null,
                createdAt = now,
                updatedAt = now
            )
        )
        dao.replaceThemeItems(
            themeId,
            selectedRevisions.mapIndexed { index, revision ->
                SyncThemeItemEntity(themeId, index, revision.revisionId, null)
            }
        )
        dao.getGroup(groupId)?.let { dao.upsertGroup(it.copy(currentThemeId = themeId, updatedAt = now)) }
        // The RPC commit is authoritative; a failed refresh must not imply the save failed.
        runCatching { refreshGroup(groupId) }
        return themeId
    }

    /** Selects an existing shared theme. Selection updates metadata; device wallpaper apply is separate. */
    suspend fun activateSharedTheme(groupId: String, themeId: String) {
        val theme = dao.getTheme(groupId, themeId)
            ?: error("That shared theme is not available locally. Refresh the group and try again.")
        val savedItems = dao.getThemeItems(themeId)
        require(savedItems.isNotEmpty()) { "This shared theme has no wallpaper items." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val items = JSONArray().apply {
            savedItems.forEach { item ->
                put(JSONObject().put("revisionId", item.revisionId).apply {
                    item.deviceId?.let { put("deviceId", it) }
                })
            }
        }
        val rawResult = rpc(
            "nurva_save_theme",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_theme", themeId)
                .put("p_name", theme.name)
                .put("p_layout", theme.layoutMode)
                .put("p_items", items)
                .put("p_activate", true),
            session
        )
        check(rawResult.trim().removeSurrounding("\"").equals(themeId, ignoreCase = true)) {
            "The server did not confirm the selected theme. Refresh the group."
        }
        val now = System.currentTimeMillis()
        dao.getGroup(groupId)?.let { dao.upsertGroup(it.copy(currentThemeId = themeId, updatedAt = now)) }
        runCatching { refreshGroup(groupId) }
    }


    /** Creates or updates a weekly shared-theme activation rule on the server. */
    suspend fun saveSharedThemeSchedule(
        groupId: String,
        scheduleId: String?,
        themeId: String,
        daysOfWeekMask: Int,
        localHour: Int,
        localMinute: Int,
        timeZoneId: String,
        enabled: Boolean
    ): String {
        validateNurvaSchedule(daysOfWeekMask, localHour, localMinute, timeZoneId)
        val theme = dao.getTheme(groupId, themeId)
            ?: error("That shared theme is not available. Refresh the group and try again.")
        require(theme.layoutMode == "shared") { "Only shared-layout themes can be scheduled right now." }
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        val id = scheduleId ?: UUID.randomUUID().toString()
        val rawResult = rpc(
            "nurva_save_schedule",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret)
                .put("p_schedule", id)
                .put("p_theme", themeId)
                .put("p_days", daysOfWeekMask)
                .put("p_hour", localHour)
                .put("p_minute", localMinute)
                .put("p_zone", timeZoneId)
                .put("p_enabled", enabled)
                .put("p_approval", false),
            session
        )
        check(rawResult.trim().removeSurrounding("\"").equals(id, ignoreCase = true)) {
            "The server did not confirm the scheduled theme. Refresh the group."
        }
        runCatching { refreshGroup(groupId) }
        return id
    }

    /** Makes one retryable wallpaper operation eligible for the next background sync. */
    suspend fun retryQueuedOperation(groupId: String, operationId: String) {
        val session = validSession()
        require(groupId in localIndex.groupIds(session.userId)) {
            "You no longer have access to this group. Refresh your groups and try again."
        }
        val deviceId = localIndex.deviceId(session.userId, groupId)
            ?: error("This device is not registered in that group.")
        localIdentity(session.userId, groupId)
        val device = dao.getDevice(deviceId)
            ?: error("This device's sync settings are not available. Refresh the group.")
        require(device.applyMode == "auto") {
            "Switch this device to Auto sync before retrying a wallpaper update."
        }
        val operation = dao.getOperation(operationId)
            ?: error("That queue item is no longer pending. Refresh the queue.")
        require(operation.groupId == groupId) {
            "That queue item does not belong to the selected group."
        }
        require(syncQueueCanRetry(operation)) {
            "That queue item is not eligible for automatic retry. Manual approvals must use the approval action."
        }
        dao.scheduleOperation(operationId, System.currentTimeMillis(), null)
    }

    /** Manual-mode devices can explicitly apply the group's current shared theme. */
    suspend fun applyActiveSharedTheme(groupId: String): String {
        refreshGroup(groupId)
        val session = validSession()
        val deviceId = localIndex.deviceId(session.userId, groupId)
            ?: error("This device is not registered in that group.")
        val device = dao.getDevice(deviceId)
            ?: error("This device's settings are not available. Refresh the group.")
        val themeId = dao.getGroup(groupId)?.currentThemeId
            ?: error("The group does not have an active theme.")
        return applySharedThemeToDevice(groupId, themeId, device)
    }

    private suspend fun processDueThemeSchedules(groupId: String) {
        val session = validSession()
        val identity = localIdentity(session.userId, groupId)
        rpc(
            "nurva_process_due_theme_schedules",
            JSONObject()
                .put("p_group", groupId)
                .put("p_device", identity.deviceId)
                .put("p_secret", identity.secret),
            session
        )
    }

    private suspend fun applyActiveSharedThemeIfNeeded(groupId: String) {
        val session = currentSession() ?: return
        val deviceId = localIndex.deviceId(session.userId, groupId) ?: return
        val device = dao.getDevice(deviceId) ?: return
        if (device.applyMode != "auto") return
        val themeId = dao.getGroup(groupId)?.currentThemeId ?: return
        val theme = dao.getTheme(groupId, themeId) ?: return
        if (theme.layoutMode != "shared") return
        if (scheduledThemeState.getString(appliedThemeKey(session.userId, groupId), null) == themeId) return
        applySharedThemeToDevice(groupId, themeId, device)
    }

    private suspend fun applySharedThemeToDevice(
        groupId: String,
        themeId: String,
        device: SyncDeviceEntity
    ): String {
        val theme = dao.getTheme(groupId, themeId)
            ?: error("The active shared theme is not available on this device. Refresh the group.")
        check(theme.layoutMode == "shared") { "Only shared-layout themes can be applied by this scheduler." }
        val firstItem = dao.getThemeItems(themeId).firstOrNull()
            ?: error("The active shared theme does not contain a wallpaper.")
        val revision = dao.getRevision(groupId, firstItem.revisionId)
            ?: error("The active theme's wallpaper metadata is missing. Refresh the group.")
        val file = downloadRevisionFile(groupId, revision)
        val target = when (device.wallpaperTarget) {
            "home" -> WallpaperTarget.HOME
            "both" -> WallpaperTarget.BOTH
            else -> WallpaperTarget.LOCK
        }
        WallpaperHelper.setWallpaperFromFile(appContext, file, target)
        val session = validSession()
        check(scheduledThemeState.edit()
            .putString(appliedThemeKey(session.userId, groupId), themeId)
            .commit()) { "The theme was applied, but its local sync marker could not be saved." }
        return theme.name
    }

    private fun appliedThemeKey(userId: String, groupId: String): String = "applied_${userId}_$groupId"

    private suspend fun persistSnapshot(groupId: String, state: JSONObject) {
        val group = state.getJSONObject("group")
        val wallpaper = state.optJSONObject("currentWallpaper")
        val groupEntity = SyncGroupEntity(
            groupId = group.getString("id"),
            displayName = group.getString("displayName"),
            ownerUserId = group.getString("ownerUserId"),
            currentRevision = group.optLong("currentRevision", 0),
            currentThemeId = group.optNullableString("currentThemeId"),
            currentAssetPath = wallpaper?.optNullableString("storagePath"),
            createdAt = 0L,
            updatedAt = parseTimestamp(group.optString("updatedAt"))
        )

        val membersJson = state.optJSONArray("members") ?: JSONArray()
        val members = (0 until membersJson.length()).mapNotNull { index ->
            val item = membersJson.optJSONObject(index) ?: return@mapNotNull null
            SyncGroupMemberEntity(
                groupId = groupId,
                userId = item.getString("userId"),
                role = item.getString("role"),
                joinedAt = parseTimestamp(item.optString("joinedAt")),
                removedAt = null
            )
        }

        val devicesJson = state.optJSONArray("devices") ?: JSONArray()
        val devices = (0 until devicesJson.length()).mapNotNull { index ->
            val item = devicesJson.optJSONObject(index) ?: return@mapNotNull null
            SyncDeviceEntity(
                deviceId = item.getString("id"),
                groupId = groupId,
                userId = item.getString("userId"),
                displayName = item.optString("displayName", "Android device"),
                wallpaperTarget = item.optString("wallpaperTarget", "lock"),
                applyMode = item.optString("applyMode", "manual"),
                lastAppliedRevision = item.optLong("lastAppliedRevision", 0),
                lastSeenAt = item.optNullableString("lastSeenAt")?.let(::parseTimestamp),
                revokedAt = null
            )
        }
        dao.replaceRemoteSnapshot(groupEntity, members, devices)

        val mosaicJson = state.optJSONArray("mosaicTiles") ?: JSONArray()
        val mosaicAssignments = (0 until mosaicJson.length()).mapNotNull { index ->
            val item = mosaicJson.optJSONObject(index) ?: return@mapNotNull null
            runCatching {
                MosaicTileAssignmentEntity(
                    groupId = groupId,
                    revision = groupEntity.currentRevision,
                    deviceId = item.getString("deviceId"),
                    tileIndex = item.getInt("tileIndex"),
                    rowIndex = item.getInt("rowIndex"),
                    columnIndex = item.getInt("columnIndex"),
                    cropLeft = item.getDouble("cropLeft").toFloat(),
                    cropTop = item.getDouble("cropTop").toFloat(),
                    cropRight = item.getDouble("cropRight").toFloat(),
                    cropBottom = item.getDouble("cropBottom").toFloat(),
                    outputWidth = item.getInt("outputWidth"),
                    outputHeight = item.getInt("outputHeight")
                )
            }.getOrNull()
        }
        if (mosaicAssignments.isNotEmpty()) dao.upsertMosaicTiles(mosaicAssignments)

        if (wallpaper != null) {
            val revisionNumber = wallpaper.getLong("revision")
            val previous = dao.getLatestRevision(groupId)?.takeIf { it.revision == revisionNumber }
            dao.upsertRevision(
                SyncWallpaperRevisionEntity(
                    revisionId = wallpaper.getString("revisionId"),
                    groupId = groupId,
                    revision = revisionNumber,
                    createdByUserId = "",
                    storagePath = wallpaper.getString("storagePath"),
                    localFilePath = previous?.localFilePath,
                    sha256 = wallpaper.getString("sha256"),
                    mimeType = wallpaper.getString("mimeType"),
                    byteSize = wallpaper.getLong("byteSize"),
                    imageWidth = wallpaper.getInt("imageWidth"),
                    imageHeight = wallpaper.getInt("imageHeight"),
                    createdAt = previous?.createdAt ?: System.currentTimeMillis(),
                    localState = previous?.localState ?: "pending_download"
                )
            )
        }
        // Mirror shared themes and their revision references into Room for offline display.
        val themesJson = state.optJSONArray("themes") ?: JSONArray()
        for (themeIndex in 0 until themesJson.length()) {
            val themeJson = themesJson.optJSONObject(themeIndex) ?: continue
            val themeId = themeJson.optString("id").takeIf { it.isNotBlank() } ?: continue
            val previousTheme = dao.getTheme(groupId, themeId)
            val now = System.currentTimeMillis()
            dao.upsertTheme(
                SyncThemeEntity(
                    themeId = themeId,
                    groupId = groupId,
                    name = themeJson.optString("name", "Shared theme").take(80),
                    layoutMode = themeJson.optString("layoutMode", "shared")
                        .takeIf { it in setOf("shared", "per_device", "mosaic") } ?: "shared",
                    description = themeJson.optString("description")
                        .takeIf { it.isNotBlank() && it != "null" },
                    createdAt = previousTheme?.createdAt ?: now,
                    updatedAt = now
                )
            )
            val themeItemJson = themeJson.optJSONArray("items") ?: JSONArray()
            val themeItems = (0 until themeItemJson.length()).mapNotNull { itemIndex ->
                val themeItem = themeItemJson.optJSONObject(itemIndex) ?: return@mapNotNull null
                val revisionId = themeItem.optString("revisionId").takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val revisionNumber = themeItem.optLong("revision", 0L)
                val storagePath = themeItem.optString("storagePath").takeIf { it.isNotBlank() && it != "null" }
                val sha256 = themeItem.optString("sha256").takeIf { it.isNotBlank() && it != "null" }
                val mimeType = themeItem.optString("mimeType").takeIf { it.isNotBlank() && it != "null" }
                if (revisionNumber > 0L && storagePath != null && sha256 != null && mimeType != null) {
                    val previousRevision = dao.getRevision(groupId, revisionId)
                    dao.upsertRevision(
                        SyncWallpaperRevisionEntity(
                            revisionId = revisionId,
                            groupId = groupId,
                            revision = revisionNumber,
                            createdByUserId = "",
                            storagePath = storagePath,
                            localFilePath = previousRevision?.localFilePath,
                            sha256 = sha256,
                            mimeType = mimeType,
                            byteSize = themeItem.optLong("byteSize", previousRevision?.byteSize ?: 0L),
                            imageWidth = themeItem.optInt("imageWidth", previousRevision?.imageWidth ?: 0),
                            imageHeight = themeItem.optInt("imageHeight", previousRevision?.imageHeight ?: 0),
                            createdAt = previousRevision?.createdAt
                                ?: themeItem.optNullableString("createdAt")?.let(::parseTimestamp)
                                ?: now,
                            localState = previousRevision?.localState ?: "pending_download"
                        )
                    )
                }
                SyncThemeItemEntity(
                    themeId = themeId,
                    position = themeItem.optInt("position", itemIndex),
                    revisionId = revisionId,
                    deviceId = themeItem.optString("deviceId")
                        .takeIf { it.isNotBlank() && it != "null" }
                )
            }
            dao.replaceThemeItems(themeId, themeItems)
        }
        val schedulesJson = state.optJSONArray("schedules") ?: JSONArray()
        val schedules = (0 until schedulesJson.length()).mapNotNull { index ->
            val item = schedulesJson.optJSONObject(index) ?: return@mapNotNull null
            val scheduleId = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SyncScheduleEntity(
                scheduleId = scheduleId,
                groupId = groupId,
                themeId = item.optNullableString("themeId"),
                daysOfWeekMask = item.optInt("daysOfWeekMask", 0),
                localHour = item.optInt("localHour", 0),
                localMinute = item.optInt("localMinute", 0),
                timeZoneId = item.optString("timeZoneId", "UTC"),
                enabled = item.optBoolean("enabled", false),
                requireApproval = item.optBoolean("requireApproval", false),
                nextRunAt = item.optNullableString("nextRunAt")?.let(::parseTimestamp),
                updatedAt = item.optNullableString("updatedAt")?.let(::parseTimestamp) ?: System.currentTimeMillis()
            )
        }
        dao.replaceSchedules(groupId, schedules)
    }

    private fun localIdentity(userId: String, groupId: String): DeviceCredentialStore.DeviceIdentity {
        val deviceId = localIndex.deviceId(userId, groupId) ?: error("This device is not registered in that group.")
        return deviceCredentials.loadIdentity(deviceId) ?: error("This device's encrypted credential is missing. Rejoin the group to register it again.")
    }

    private fun validSession(): AuthSession {
        val current = sessionStore.load() ?: error("Sign in to your Nurva account first.")
        if (current.expiresAtEpochSeconds > Instant.now().epochSecond + 90) return current
        return try {
            val refreshed = requestJson(
                path = "/auth/v1/token?grant_type=refresh_token",
                body = JSONObject().put("refresh_token", current.refreshToken),
                bearer = null
            )
            adoptSession(refreshed) ?: throw IllegalStateException("Your session expired. Sign in again.")
        } catch (error: HttpStatusException) {
            // A rejected refresh token is terminal; transient server/network errors must not erase it.
            if (error.statusCode in 400..499) sessionStore.clear()
            throw IllegalStateException(
                if (error.statusCode in 400..499) "Your session expired. Sign in again."
                else "Nurva could not refresh your session. Check your connection and try again.",
                error
            )
        } catch (error: Exception) {
            throw IllegalStateException("Nurva could not refresh your session. Check your connection and try again.", error)
        }
    }

    private fun adoptSession(response: JSONObject): AuthSession? {
        val nestedSession = response.optJSONObject("session") ?: response
        val user = response.optJSONObject("user") ?: nestedSession.optJSONObject("user") ?: response
        val accessToken = nestedSession.optString("access_token").takeIf { it.isNotBlank() } ?: return null
        val refreshToken = nestedSession.optString("refresh_token").takeIf { it.isNotBlank() } ?: return null
        val userId = user.optString("id").takeIf { it.isNotBlank() }
            ?: nestedSession.optJSONObject("user")?.optString("id")?.takeIf { it.isNotBlank() }
            ?: error("The authentication response did not include a user ID.")
        val session = AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSeconds = Instant.now().epochSecond + nestedSession.optLong("expires_in", 3600),
            userId = userId,
            email = user.optString("email"),
            displayName = user.optJSONObject("user_metadata")?.optString("display_name").orEmpty()
        )
        sessionStore.save(session)
        return session
    }

    fun updateProfile(displayName: String): AuthSession {
        val normalizedName = displayName.trim()
        require(normalizedName.length in 1..60) { "Enter a display name between 1 and 60 characters." }
        val session = validSession()
        val response = JSONObject(
            requestPutText(
                path = "/auth/v1/user",
                body = JSONObject().put("data", JSONObject().put("display_name", normalizedName)),
                bearer = session.accessToken
            )
        )
        val userMetadata = response.optJSONObject("user_metadata")
        val updated = session.copy(
            displayName = userMetadata?.optString("display_name")
                ?.takeIf { it.isNotBlank() } ?: normalizedName
        )
        sessionStore.save(updated)
        return updated
    }

    private fun rpc(name: String, args: JSONObject, session: AuthSession = validSession()): String =
        requestText("/rest/v1/rpc/$name", args, session.accessToken)

    private fun requestJson(path: String, body: JSONObject, bearer: String?): JSONObject =
        JSONObject(requestText(path, body, bearer))

    private fun requestText(path: String, body: JSONObject?, bearer: String?): String {
        requireConfiguration()
        val builder = Request.Builder()
            .url(baseUrl + path)
            .header("apikey", publishableKey)
            .header("Accept", "application/json")
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        val payload = body?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
        return executeRequest(builder.post(payload ?: ByteArray(0).toRequestBody(null)).build())
    }

    private fun requestPutText(path: String, body: JSONObject, bearer: String): String {
        requireConfiguration()
        val request = Request.Builder()
            .url(baseUrl + path)
            .header("apikey", publishableKey)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $bearer")
            .put(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeRequest(request)
    }

    private fun executeRequest(request: Request): String {
        return try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = runCatching {
                        val json = JSONObject(text)
                        json.optString("msg").ifBlank {
                            json.optString("message").ifBlank { json.optString("error_description") }
                        }
                    }.getOrNull().orEmpty()
                    throw HttpStatusException(
                        response.code,
                        detail.ifBlank { "Nurva server returned HTTP ${response.code}." }
                    )
                }
                text
            }
        } catch (error: IOException) {
            throw IllegalStateException("Network request failed. Check your connection and try again.", error)
        }
    }

    private class HttpStatusException(
        val statusCode: Int,
        message: String
    ) : IllegalStateException(message)

    private fun requireConfiguration() {
        check(isConfigured()) {
            "Nurva cloud is not configured. Add NURVA_SUPABASE_URL and NURVA_SUPABASE_PUBLISHABLE_KEY to local.properties, then rebuild."
        }
    }

    private fun deviceName(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80).ifBlank { "Android device" }

    private class LocalDeviceIndex(context: Context) {
        private val prefs = context.getSharedPreferences("nurva_local_device_index", Context.MODE_PRIVATE)

        fun remember(userId: String, groupId: String, deviceId: String) {
            val groups = prefs.getStringSet(groupKey(userId), mutableSetOf()).orEmpty().toMutableSet()
            groups.add(groupId)
            check(
                prefs.edit()
                    .putStringSet(groupKey(userId), groups)
                    .putString(deviceKey(userId, groupId), deviceId)
                    .commit()
            ) { "Could not save this device's group registration." }
        }

        fun groupIds(userId: String): Set<String> = prefs.getStringSet(groupKey(userId), mutableSetOf()).orEmpty().toSet()
        fun deviceId(userId: String, groupId: String): String? = prefs.getString(deviceKey(userId, groupId), null)

        fun forgetGroup(userId: String, groupId: String): Boolean {
            val groups = prefs.getStringSet(groupKey(userId), mutableSetOf()).orEmpty().toMutableSet()
            groups.remove(groupId)
            return prefs.edit()
                .putStringSet(groupKey(userId), groups)
                .remove(deviceKey(userId, groupId))
                .commit()
        }

        private fun groupKey(userId: String) = "groups_$userId"
        private fun deviceKey(userId: String, groupId: String) = "device_${userId}_$groupId"
    }

    companion object {
        const val UPLOAD_PENDING = "pending"
        const val UPLOAD_UPLOADING = "uploading"
        const val UPLOAD_RETRYING = "retrying"
        const val UPLOAD_CANCELLED = "cancelled"
        private const val MAX_WALLPAPER_BYTES = 50L * 1024L * 1024L
        private const val MAX_IMAGE_PIXELS = 60_000_000L
        private val SUPPORTED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private fun JSONObject.optNullableString(key: String): String? =
            if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

        private fun parseTimestamp(value: String): Long =
            runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(0L)
    }
}
