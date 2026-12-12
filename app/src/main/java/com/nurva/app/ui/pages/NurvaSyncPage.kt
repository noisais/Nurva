package com.nurva.app.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ScreenLockLandscape
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.sync.auth.deviceLastSeenLabel
import com.nurva.app.sync.auth.deviceSyncStatusLabel
import com.nurva.app.sync.auth.NurvaRepository
import com.nurva.app.sync.auth.NurvaInvite
import com.nurva.app.sync.auth.canRemoveNurvaMember
import com.nurva.app.sync.auth.nurvaScheduleDaysLabel
import com.nurva.app.sync.auth.parseNurvaScheduleTime
import com.nurva.app.sync.auth.syncQueueCanRetry
import com.nurva.app.sync.auth.syncQueueDetail
import com.nurva.app.sync.auth.syncQueueStatusLabel
import com.nurva.app.ui.models.MainModel
import com.nurva.app.ui.components.NurvaOfflineBanner
import com.nurva.app.ui.components.rememberNurvaOnlineState
import com.nurva.app.sync.db.SyncDeviceEntity
import com.nurva.app.sync.db.SyncOutboxEntity
import com.nurva.app.sync.db.SyncGroupEntity
import com.nurva.app.sync.db.SyncGroupMemberEntity
import com.nurva.app.sync.db.SyncScheduleEntity
import com.nurva.app.sync.db.SyncThemeEntity
import com.nurva.app.sync.db.SyncWallpaperRevisionEntity
import com.nurva.app.sync.db.NurvaUploadJobEntity
import com.nurva.app.util.NurvaSyncWorker
import com.nurva.app.util.NurvaWallpaperUploadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun NurvaSyncPage(viewModel: MainModel, onBrowseWallpapers: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { NurvaRepository(context.applicationContext) }
    val dao = remember { DatabaseHolder.Database.nurvaSyncDao() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var session by remember { mutableStateOf(repository.currentSession()) }
    var email by rememberSaveable { mutableStateOf("") }
    var profileName by rememberSaveable { mutableStateOf(repository.currentSession()?.displayName.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var isSignUp by rememberSaveable { mutableStateOf(false) }
    var isRecoveringPassword by rememberSaveable { mutableStateOf(false) }
    var groupName by rememberSaveable { mutableStateOf("") }
    var inviteToken by remember { mutableStateOf("") }
    var selectedGroupId by rememberSaveable { mutableStateOf("") }
    var inviteRole by rememberSaveable { mutableStateOf("editor") }
    var inviteMenuExpanded by remember { mutableStateOf(false) }
    var createdInviteLink by remember { mutableStateOf("") }
    var createdInviteId by remember { mutableStateOf("") }
    var invites by remember { mutableStateOf(emptyList<NurvaInvite>()) }
    var publishAsMosaic by rememberSaveable { mutableStateOf(false) }
    var showMosaicOrderDialog by remember { mutableStateOf(false) }
    var memberToRemove by remember(selectedGroupId) { mutableStateOf<SyncGroupMemberEntity?>(null) }
    var memberToTransferOwnership by remember(selectedGroupId) { mutableStateOf<SyncGroupMemberEntity?>(null) }
    var groupToDelete by remember(selectedGroupId) { mutableStateOf<SyncGroupEntity?>(null) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var mosaicDeviceOrder by remember { mutableStateOf(emptyList<String>()) }
    var mosaicDeviceNames by remember { mutableStateOf(emptyMap<String, String>()) }
    var pendingMosaicUri by remember { mutableStateOf<Uri?>(null) }
    var pendingMosaicGroupId by remember { mutableStateOf("") }
    var showMosaicPreviewDialog by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("") }
    var sharedThemeName by rememberSaveable { mutableStateOf("") }
    var selectedThemeRevisionIds by remember(selectedGroupId) { mutableStateOf(emptyList<String>()) }
    var scheduleThemeId by rememberSaveable(selectedGroupId) { mutableStateOf("") }
    var scheduleTime by rememberSaveable(selectedGroupId) { mutableStateOf("09:00") }
    var scheduleDaysMask by rememberSaveable(selectedGroupId) { mutableStateOf(127) }
    var scheduleThemeMenuExpanded by remember { mutableStateOf(false) }

    fun queueWallpaperUpload(uri: Uri, groupId: String, useMosaic: Boolean) {
        scope.launch {
            isBusy = true
            errorMessage = ""
            statusMessage = ""
            try {
                val jobId = withContext(Dispatchers.IO) {
                    repository.enqueueWallpaperUpload(
                        groupId, uri, mosaic = useMosaic,
                        mosaicDeviceOrder = mosaicDeviceOrder.takeIf { useMosaic }
                    )
                }
                NurvaWallpaperUploadWorker.enqueue(context, jobId)
                statusMessage = if (useMosaic) "Panorama upload queued. It will resume after network interruptions."
                else "Wallpaper upload queued. It will resume after network interruptions."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.message ?: "Could not publish wallpaper."
            } finally {
                isBusy = false
            }
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val groupId = selectedGroupId
        val useMosaic = publishAsMosaic
        publishAsMosaic = false
        if (uri != null && groupId.isNotBlank()) {
            if (useMosaic) {
                pendingMosaicUri = uri
                pendingMosaicGroupId = groupId
                showMosaicPreviewDialog = true
            } else {
                queueWallpaperUpload(uri, groupId, useMosaic = false)
            }
        }
    }

    val allGroups by dao.observeGroups().collectAsState(initial = emptyList())
    val groups = remember(allGroups, session?.userId) {
        val userId = session?.userId
        if (userId == null) emptyList() else allGroups.filter { it.groupId in repository.localGroupIds(userId) }
    }
    val membersFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncGroupMemberEntity>()) else dao.observeMembers(selectedGroupId)
    }
    val devicesFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncDeviceEntity>()) else dao.observeDevices(selectedGroupId)
    }
    val members by membersFlow.collectAsState(initial = emptyList())
    val devices by devicesFlow.collectAsState(initial = emptyList())
    val themesFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncThemeEntity>()) else dao.observeThemes(selectedGroupId)
    }
    val themes by themesFlow.collectAsState(initial = emptyList())
    val revisionsFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncWallpaperRevisionEntity>()) else dao.observeRevisions(selectedGroupId)
    }
    val revisions by revisionsFlow.collectAsState(initial = emptyList())
    val schedulesFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncScheduleEntity>()) else dao.observeSchedules(selectedGroupId)
    }
    val schedules by schedulesFlow.collectAsState(initial = emptyList())
    val queueOperationsFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<SyncOutboxEntity>())
        else dao.observeOperations(selectedGroupId)
    }
    val queueOperations by queueOperationsFlow.collectAsState(initial = emptyList())
    val uploadJobsFlow = remember(selectedGroupId) {
        if (selectedGroupId.isBlank()) flowOf(emptyList<NurvaUploadJobEntity>())
        else dao.observeUploadJobs(selectedGroupId)
    }
    val uploadJobs by uploadJobsFlow.collectAsState(initial = emptyList())
    val schedulableThemes = remember(themes) { themes.filter { it.layoutMode == "shared" } }
    val activeDevices = remember(devices) {
        devices.filter { it.revokedAt == null }
            .sortedWith(compareBy<SyncDeviceEntity> { it.displayName.lowercase() }.thenBy { it.deviceId })
    }
    val selectedGroup = groups.firstOrNull { it.groupId == selectedGroupId }
    val signedInUserRole = members.firstOrNull { it.userId == session?.userId }?.role
    val currentDeviceId = selectedGroupId.takeIf { it.isNotBlank() }?.let(repository::currentDeviceId)
    val thisDevice = devices.firstOrNull { it.deviceId == currentDeviceId }
    var accountExpanded by rememberSaveable { mutableStateOf(false) }
    var groupSetupExpanded by rememberSaveable(groups.isEmpty()) { mutableStateOf(groups.isEmpty()) }
    var selectedGroupTab by rememberSaveable(selectedGroupId) { mutableStateOf(0) }

    LaunchedEffect(selectedGroupId) {
        createdInviteLink = ""
        createdInviteId = ""
        invites = emptyList()
        if (selectedGroupId.isNotBlank()) {
            runCatching {
                withContext(Dispatchers.IO) { repository.listInvites(selectedGroupId) }
            }.onSuccess { invites = it }.onFailure { invites = emptyList() }
            runCatching {
                withContext(Dispatchers.IO) { repository.refreshWallpaperHistory(selectedGroupId) }
            }
        }
    }
    LaunchedEffect(selectedGroupId, schedulableThemes) {
        if (schedulableThemes.none { it.themeId == scheduleThemeId }) {
            scheduleThemeId = schedulableThemes.firstOrNull()?.themeId.orEmpty()
        }
    }
    LaunchedEffect(selectedGroupId, revisions) {
        val availableIds = revisions.map { it.revisionId }.toSet()
        selectedThemeRevisionIds = selectedThemeRevisionIds.filter { it in availableIds }
        if (selectedThemeRevisionIds.isEmpty() && revisions.isNotEmpty()) {
            selectedThemeRevisionIds = listOf(revisions.first().revisionId)
        }
    }
    LaunchedEffect(groups) {
        if (groups.isNotEmpty() && groups.none { it.groupId == selectedGroupId }) {
            selectedGroupId = groups.first().groupId
        }
    }
    LaunchedEffect(viewModel.pendingInviteToken) {
        if (viewModel.pendingInviteToken.isNotBlank()) {
            inviteToken = viewModel.pendingInviteToken
            viewModel.pendingInviteToken = ""
            statusMessage = "Invite link received. Sign in, then tap Join group."
        }
    }
    LaunchedEffect(session?.userId, session?.displayName) {
        profileName = session?.displayName.orEmpty()
        if (session != null) {
            NurvaSyncWorker.enqueueNow(context)
            NurvaWallpaperUploadWorker.enqueueRecoverable(context)
            runCatching { withContext(Dispatchers.IO) { repository.refreshGroups() } }
                .onFailure {
                    if (repository.currentSession() == null) session = null
                    errorMessage = it.message ?: "Groups could not refresh."
                }
        }
    }
    val isOnline by rememberNurvaOnlineState()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        if (!isOnline) {
            NurvaOfflineBanner(onRetry = {
                NurvaSyncWorker.enqueueNow(context)
                statusMessage = "Retry requested. Waiting for an available network."
            })
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Your shared spaces", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Manage groups, invite people, and keep wallpapers in sync across devices.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (isBusy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
            Text("Working…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (errorMessage.isNotBlank()) FeedbackMessage(errorMessage, isError = true)
        if (statusMessage.isNotBlank()) FeedbackMessage(statusMessage, isError = false)

        if (!repository.isConfigured()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cloud connection needs setup", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        "Add NURVA_SUPABASE_URL and NURVA_SUPABASE_PUBLISHABLE_KEY to the app's local.properties file or GitHub Actions secrets, then rebuild. Never put a service-role or secret key in the app.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (isRecoveringPassword) {
            PasswordRecoveryCard(
                email = email,
                onEmailChange = { email = it },
                code = recoveryCode,
                onCodeChange = { recoveryCode = it },
                password = newPassword,
                onPasswordChange = { newPassword = it },
                enabled = repository.isConfigured() && !isBusy,
                isBusy = isBusy,
                onCancel = {
                    isRecoveringPassword = false
                    recoveryCode = ""
                    newPassword = ""
                },
                onResend = {
                    scope.launch {
                        isBusy = true
                        errorMessage = ""
                        statusMessage = ""
                        try {
                            withContext(Dispatchers.IO) {
                                repository.requestPasswordRecovery(email)
                            }
                            statusMessage = "If an account exists for that email, a recovery code will be sent."
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            errorMessage = error.message ?: "Could not resend the recovery code."
                        } finally {
                            isBusy = false
                        }
                    }
                },
                onSubmit = {
                    scope.launch {
                        isBusy = true
                        errorMessage = ""
                        statusMessage = ""
                        try {
                            withContext(Dispatchers.IO) {
                                repository.completePasswordRecovery(email, recoveryCode, newPassword)
                            }
                            isRecoveringPassword = false
                            recoveryCode = ""
                            newPassword = ""
                            confirmNewPassword = ""
                            currentPassword = ""
                            session = null
                            statusMessage = "Password updated. Sign in with your new password."
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            errorMessage = error.message ?: "Could not update your password."
                        } finally {
                            isBusy = false
                        }
                    }
                }
            )
        } else if (session == null) {
            AuthCard(
                email = email,
                onEmailChange = { email = it },
                password = password,
                onPasswordChange = { password = it },
                isSignUp = isSignUp,
                onToggleMode = { isSignUp = !isSignUp; errorMessage = ""; statusMessage = "" },
                enabled = repository.isConfigured() && !isBusy,
                isBusy = isBusy,
                onSubmit = {
                    scope.launch {
                        isBusy = true
                        errorMessage = ""
                        statusMessage = ""
                        try {
                            val result = withContext(Dispatchers.IO) {
                                if (isSignUp) repository.signUp(email, password)
                                else repository.signIn(email, password)
                            }
                            if (result != null) {
                                session = result
                                password = ""
                                statusMessage = "Signed in as ${result.email}."
                            } else {
                                password = ""
                                statusMessage = "Account request sent. Check your email for confirmation, then sign in here."
                                isSignUp = false
                            }
                        } catch (error: Exception) {
                            errorMessage = error.message ?: "Account request failed."
                        } finally {
                            isBusy = false
                        }
                    }
                },
                onForgotPassword = {
                    scope.launch {
                        isBusy = true
                        errorMessage = ""
                        statusMessage = ""
                        try {
                            withContext(Dispatchers.IO) {
                                repository.requestPasswordRecovery(email)
                            }
                            statusMessage = "If an account exists for that email, a recovery code will be sent."
                            isRecoveringPassword = true
                            recoveryCode = ""
                            newPassword = ""
                            confirmNewPassword = ""
                            currentPassword = ""
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            errorMessage = error.message ?: "Could not request password recovery."
                        } finally {
                            isBusy = false
                        }
                    }
                }
            )
        } else {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Signed in", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(session?.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { accountExpanded = !accountExpanded }) {
                            Text(if (accountExpanded) "Hide" else "Manage")
                        }
                    }
                    if (accountExpanded) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it.take(60) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Display name") },
                        singleLine = true
                    )
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && profileName.trim().isNotEmpty() &&
                            profileName.trim() != session?.displayName,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                errorMessage = ""
                                statusMessage = ""
                                try {
                                    session = withContext(Dispatchers.IO) {
                                        repository.updateProfile(profileName)
                                    }
                                    statusMessage = "Profile updated."
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: "Could not update your profile."
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) { Text("Save profile") }
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Current password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New password (8+ characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmNewPassword,
                        onValueChange = { confirmNewPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Confirm new password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && currentPassword.isNotBlank() &&
                            newPassword.length >= 8 && newPassword == confirmNewPassword,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                errorMessage = ""
                                statusMessage = ""
                                try {
                                    withContext(Dispatchers.IO) {
                                        repository.changePassword(currentPassword, newPassword)
                                    }
                                    currentPassword = ""
                                    newPassword = ""
                                    confirmNewPassword = ""
                                    statusMessage = "Password updated."
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: "Could not update your password."
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) { Text("Change password") }
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                try { withContext(Dispatchers.IO) { repository.signOut() } }
                                catch (_: Exception) { /* Local session is cleared even when the network is unavailable. */ }
                                session = null
                                currentPassword = ""
                                newPassword = ""
                                confirmNewPassword = ""
                                selectedGroupId = ""
                                createdInviteLink = ""
                                createdInviteId = ""
                                statusMessage = "Signed out."
                                isBusy = false
                            }
                        }
                    ) { Text("Sign out") }
                    TextButton(
                        enabled = !isBusy && currentPassword.isNotBlank(),
                        onClick = { showDeleteAccountDialog = true }
                    ) {
                        Text("Delete account", color = MaterialTheme.colorScheme.error)
                    }
                    }
                }
            }

            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Create or join a group",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { groupSetupExpanded = !groupSetupExpanded }) {
                        Text(if (groupSetupExpanded) "Hide" else "Add")
                    }
                }
            }
            if (groupSetupExpanded) {
            SectionCard(title = "Create a group", subtitle = "Start a shared wallpaper space.") {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    singleLine = true
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy && groupName.trim().isNotEmpty(),
                    onClick = {
                        scope.launch {
                            isBusy = true; errorMessage = ""; statusMessage = ""
                            try {
                                val id = withContext(Dispatchers.IO) { repository.createGroup(groupName) }
                                selectedGroupId = id
                                groupName = ""
                                statusMessage = "Group created. This device is registered as its owner."
                            } catch (error: Exception) { errorMessage = error.message ?: "Could not create group." }
                            finally { isBusy = false }
                        }
                    }
                ) { Text("Create group") }
            }

            SectionCard(title = "Join a group", subtitle = "Paste an invite token or open a Nurva invite link on this device.") {
                OutlinedTextField(
                    value = inviteToken,
                    onValueChange = { inviteToken = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Invite link or token") },
                    minLines = 2
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy && inviteToken.trim().isNotEmpty(),
                    onClick = {
                        scope.launch {
                            isBusy = true; errorMessage = ""; statusMessage = ""
                            try {
                                val id = withContext(Dispatchers.IO) { repository.joinGroup(inviteToken) }
                                selectedGroupId = id
                                inviteToken = ""
                                statusMessage = "You joined the group. This device is registered."
                            } catch (error: Exception) { errorMessage = error.message ?: "Could not join group." }
                            finally { isBusy = false }
                        }
                    }
                ) { Text("Join group") }
            }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your groups", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                try { withContext(Dispatchers.IO) { repository.refreshGroups() }; statusMessage = "Groups refreshed." }
                                catch (error: Exception) { errorMessage = error.message ?: "Refresh failed." }
                                finally { isBusy = false }
                            }
                        }
                    ) { Text("Refresh") }
                }
                if (groups.isEmpty()) {
                    Text("No groups yet. Create one above or join with an invitation.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    groups.forEach { group ->
                        GroupSelector(group = group, selected = group.groupId == selectedGroupId, onClick = { selectedGroupId = group.groupId })
                    }
                }
            }

            if (selectedGroup != null) {
                SectionCard(title = selectedGroup.displayName, subtitle = "Revision ${selectedGroup.currentRevision} · ${members.size} members · ${devices.size} active devices") {
                    if (signedInUserRole == "owner") {
                        TextButton(
                            enabled = !isBusy,
                            onClick = { groupToDelete = selectedGroup }
                        ) {
                            Text("Delete this group", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Wallpaper", "Themes", "People").forEachIndexed { index, label ->
                            val selected = selectedGroupTab == index
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .selectable(
                                        selected = selected,
                                        role = Role.Tab,
                                        onClick = { selectedGroupTab = index }
                                    ),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = label,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    if (selectedGroupTab == 0) {
                    Text("Shared wallpaper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (selectedGroup.currentRevision > 0L) "Latest published revision: ${selectedGroup.currentRevision}" else "No wallpaper has been published to this group yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && signedInUserRole in setOf("owner", "admin", "editor"),
                        onClick = {
                            publishAsMosaic = false
                            wallpaperPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
                        }
                    ) { Text("Publish shared wallpaper") }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && activeDevices.size in 2..100 && signedInUserRole in setOf("owner", "admin", "editor"),
                        onClick = {
                            mosaicDeviceOrder = activeDevices.map { it.deviceId }
                            mosaicDeviceNames = activeDevices.associate { it.deviceId to it.displayName }
                            showMosaicOrderDialog = true
                        }
                    ) { Text("Arrange panorama · ${activeDevices.size} devices") }
                    Text(
                        "Choose the left-to-right order of devices before selecting a panorama. Each device receives its matching slice.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    uploadJobs.forEach { upload ->
                        Card(shape = RoundedCornerShape(16.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    when (upload.status) {
                                        NurvaRepository.UPLOAD_UPLOADING -> "Uploading · ${(upload.progress * 100).toInt()}%"
                                        NurvaRepository.UPLOAD_RETRYING -> "Upload paused · retry ${upload.attempts}"
                                        else -> "Upload queued"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (upload.status == NurvaRepository.UPLOAD_UPLOADING) {
                                    LinearProgressIndicator(
                                        progress = { upload.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                upload.lastError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (upload.status == NurvaRepository.UPLOAD_RETRYING) {
                                        TextButton(onClick = {
                                            scope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) { repository.retryWallpaperUpload(upload.jobId) }
                                                    NurvaWallpaperUploadWorker.enqueue(context, upload.jobId, replace = true)
                                                    statusMessage = "Wallpaper upload retry queued."
                                                } catch (error: CancellationException) {
                                                    throw error
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not retry this upload."
                                                }
                                            }
                                        }) { Text("Retry now") }
                                    }
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                NurvaWallpaperUploadWorker.cancel(context, upload.jobId)
                                                withContext(Dispatchers.IO) { repository.cancelWallpaperUpload(upload.jobId) }
                                                statusMessage = "Wallpaper upload cancelled."
                                            } catch (error: CancellationException) {
                                                throw error
                                            } catch (error: Exception) {
                                                errorMessage = error.message ?: "Could not cancel this upload."
                                            }
                                        }
                                    }) { Text("Cancel", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                    if (thisDevice != null && selectedGroup.currentRevision > thisDevice.lastAppliedRevision) {
                        Text(
                            if (thisDevice.applyMode == "manual") {
                                "Revision ${selectedGroup.currentRevision} is waiting for your approval."
                            } else {
                                "Revision ${selectedGroup.currentRevision} is queued for automatic sync."
                            },
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (thisDevice != null) {
                        Text("This device's sync settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        DeviceSyncPreferences(
                            device = thisDevice,
                            enabled = !isBusy,
                            onChange = { target, mode ->
                                scope.launch {
                                    isBusy = true
                                    errorMessage = ""
                                    statusMessage = ""
                                    try {
                                        withContext(Dispatchers.IO) {
                                            repository.updateDevicePreferences(selectedGroup.groupId, target, mode)
                                        }
                                        NurvaSyncWorker.enqueueNow(context)
                                        statusMessage = "This device's sync preferences were saved."
                                    } catch (error: Exception) {
                                        errorMessage = error.message ?: "Could not save device preferences."
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            }
                        )
                    }
                    if (selectedGroup.currentRevision > 0L) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isBusy && thisDevice != null,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    errorMessage = ""
                                    statusMessage = ""
                                    try {
                                        val revision = withContext(Dispatchers.IO) {
                                            repository.applyLatestWallpaper(selectedGroup.groupId)
                                        }
                                        statusMessage = "Revision $revision downloaded, verified and applied to this device."
                                    } catch (error: Exception) {
                                        errorMessage = error.message ?: "Could not download or apply the group wallpaper."
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            }
                        ) {
                            Text(if (thisDevice?.applyMode == "manual") "Approve & apply latest" else "Apply latest now")
                        }
                    }

                    if (revisions.isNotEmpty()) {
                        Text("Wallpaper history", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Apply here changes only this device. Restore for group publishes the selected image as a new shared revision for every device.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        revisions.forEach { revision ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        "Revision ${revision.revision}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "${revision.imageWidth}×${revision.imageHeight} · ${revision.mimeType}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (revision.localState == "download_failed") {
                                        Text(
                                            "Download failed. Apply here or restore for group to retry.",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    } else if (revision.localState == "downloading") {
                                        Text(
                                            "Downloading and verifying…",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                TextButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            errorMessage = ""
                                            statusMessage = ""
                                            try {
                                                val applied = withContext(Dispatchers.IO) {
                                                    repository.applyRevisionWallpaper(
                                                        selectedGroup.groupId,
                                                        revision.revisionId
                                                    )
                                                }
                                                statusMessage = "Revision $applied was applied on this device. Group current wallpaper was not changed."
                                            } catch (error: CancellationException) {
                                                throw error
                                            } catch (error: Exception) {
                                                errorMessage = error.message ?: "Could not apply that wallpaper revision here."
                                            } finally {
                                                isBusy = false
                                            }
                                        }
                                    }
                                ) { Text("Apply here") }
                                if (revision.revision != selectedGroup.currentRevision) {
                                    TextButton(
                                        enabled = !isBusy && signedInUserRole in setOf("owner", "admin", "editor"),
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                errorMessage = ""
                                                statusMessage = ""
                                                try {
                                                    val jobId = withContext(Dispatchers.IO) {
                                                        repository.enqueueWallpaperRestore(
                                                            selectedGroup.groupId,
                                                            revision.revisionId
                                                        )
                                                    }
                                                    NurvaWallpaperUploadWorker.enqueue(context, jobId)
                                                    statusMessage = "Restore queued. It will publish as a new group revision after upload."
                                                } catch (error: CancellationException) {
                                                    throw error
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not queue this wallpaper for group restore."
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        }
                                    ) { Text("Restore group") }
                                }
                            }
                        }
                    }

                    // NURVA_SYNC_QUEUE_DASHBOARD_BEGIN
                    Text("Sync queue", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val retryPendingCount = queueOperations.count { syncQueueStatusLabel(it) == "Retry pending" }
                    val approvalPendingCount = queueOperations.count { syncQueueStatusLabel(it) == "Waiting for approval" }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${queueOperations.size} pending operations", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "$retryPendingCount needing retry · $approvalPendingCount awaiting approval",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(
                            enabled = !isBusy,
                            onClick = {
                                NurvaSyncWorker.enqueueNow(context)
                                statusMessage = "A sync run was requested. It will start when Android allows connected background work."
                            }
                        ) { Text("Sync now") }
                    }
                    if (queueOperations.isEmpty()) {
                        Text("This group's local sync queue is clear.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        queueOperations.forEach { operation ->
                            val queuedAt = runCatching {
                                Instant.ofEpochMilli(operation.createdAt)
                                    .atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("MMM d, HH:mm"))
                            }.getOrNull()
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (operation.operationType == "apply_wallpaper") "Wallpaper update" else operation.operationType.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(syncQueueStatusLabel(operation), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                }
                                Text(
                                    (if (operation.attempts == 1) "1 attempt" else "${operation.attempts} attempts") +
                                        (queuedAt?.let { " · added $it" } ?: ""),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                syncQueueDetail(operation)?.let { detail ->
                                    Text("Last error: $detail", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                                if (syncQueueCanRetry(operation) && thisDevice?.applyMode == "auto") {
                                    OutlinedButton(
                                        enabled = !isBusy,
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                errorMessage = ""
                                                statusMessage = ""
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        repository.retryQueuedOperation(selectedGroup.groupId, operation.operationId)
                                                    }
                                                    NurvaSyncWorker.enqueueNow(context)
                                                    statusMessage = "Retry requested. The wallpaper will be retried when connected background work runs."
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not retry this queue item."
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        }
                                    ) { Text("Retry now") }
                                } else if (syncQueueCanRetry(operation)) {
                                    Text(
                                        if (thisDevice == null) "This device's sync settings are unavailable. Refresh the group."
                                        else "Switch this device to Auto sync to enable retry.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                    // NURVA_SYNC_QUEUE_DASHBOARD_END
                    } else if (selectedGroupTab == 1) {
                    // SHARED_THEMES_UI_BEGIN
                    Text("Shared themes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Build a shared theme from wallpaper revisions already known on this device, then select the group's active theme.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = sharedThemeName,
                        onValueChange = { sharedThemeName = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New theme name") },
                        singleLine = true,
                        supportingText = { Text("Select one or more published revisions below.") }
                    )
                    if (revisions.isEmpty()) {
                        Text("No published wallpaper revisions are cached yet. Publish a wallpaper and refresh the group first.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        revisions.forEach { revision ->
                            val selected = revision.revisionId in selectedThemeRevisionIds
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !isBusy,
                                onClick = {
                                    selectedThemeRevisionIds = if (selected) {
                                        selectedThemeRevisionIds.filterNot { it == revision.revisionId }
                                    } else {
                                        selectedThemeRevisionIds + revision.revisionId
                                    }
                                }
                            ) {
                                Text("${if (selected) "✓  " else "＋  "}Revision ${revision.revision} · ${revision.imageWidth}×${revision.imageHeight}")
                            }
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy && selectedThemeRevisionIds.isNotEmpty() &&
                            selectedThemeRevisionIds.size <= 100 &&
                            sharedThemeName.trim().isNotEmpty() &&
                            signedInUserRole in setOf("owner", "admin", "editor"),
                        onClick = {
                            scope.launch {
                                isBusy = true
                                errorMessage = ""
                                statusMessage = ""
                                try {
                                    val savedName = sharedThemeName.trim()
                                    val revisionIds = selectedThemeRevisionIds.toList()
                                    withContext(Dispatchers.IO) {
                                        repository.saveSharedTheme(selectedGroup.groupId, savedName, revisionIds)
                                    }
                                    sharedThemeName = ""
                                    statusMessage = "Shared theme '$savedName' saved and selected for this group. Theme selection does not automatically apply or rotate wallpapers yet."
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: "Could not save the shared theme."
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) { Text("Create and activate shared theme") }
                    if (themes.isEmpty()) {
                        Text("No shared themes saved yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        themes.forEach { theme ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(theme.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(theme.layoutMode.replace('_', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selectedGroup.currentThemeId == theme.themeId) {
                                    Text("ACTIVE", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                } else {
                                    TextButton(
                                        enabled = !isBusy && signedInUserRole in setOf("owner", "admin", "editor"),
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                errorMessage = ""
                                                statusMessage = ""
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        repository.activateSharedTheme(selectedGroup.groupId, theme.themeId)
                                                    }
                                                    statusMessage = "'${theme.name}' is now the selected group theme. Wallpaper application is still controlled by each device's sync settings."
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not select this theme."
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        }
                                    ) { Text("Select") }
                                }
                            }
                        }
                    }
                    // SHARED_THEMES_UI_END



                    // SCHEDULED_SHARED_THEME_CHANGES_BEGIN
                    Text("Scheduled theme changes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Set a weekly time for this group to activate a shared theme. Connected devices check schedules during background sync; Auto devices apply the theme's first wallpaper. Manual devices can apply it below. Times use the schedule's saved time zone.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (schedulableThemes.isEmpty()) {
                        Text("Create a shared theme before scheduling a change.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { scheduleThemeMenuExpanded = true }) {
                                Text("Theme: ${schedulableThemes.firstOrNull { it.themeId == scheduleThemeId }?.name ?: "Choose theme"}")
                            }
                            DropdownMenu(expanded = scheduleThemeMenuExpanded, onDismissRequest = { scheduleThemeMenuExpanded = false }) {
                                schedulableThemes.forEach { theme ->
                                    DropdownMenuItem(
                                        text = { Text(theme.name) },
                                        onClick = { scheduleThemeId = theme.themeId; scheduleThemeMenuExpanded = false }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = scheduleTime,
                            onValueChange = { scheduleTime = it.take(5) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Local time (24-hour HH:mm)") },
                            singleLine = true,
                            supportingText = { Text("Time zone: ${ZoneId.systemDefault().id}") }
                        )
                        val dayChoices = listOf("Mon" to 1, "Tue" to 2, "Wed" to 4, "Thu" to 8, "Fri" to 16, "Sat" to 32, "Sun" to 64)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                dayChoices.take(4).forEach { (label, bit) ->
                                    OutlinedButton(
                                        enabled = !isBusy,
                                        onClick = { scheduleDaysMask = scheduleDaysMask xor bit }
                                    ) { Text(if (scheduleDaysMask and bit != 0) "✓ $label" else label) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                dayChoices.drop(4).forEach { (label, bit) ->
                                    OutlinedButton(
                                        enabled = !isBusy,
                                        onClick = { scheduleDaysMask = scheduleDaysMask xor bit }
                                    ) { Text(if (scheduleDaysMask and bit != 0) "✓ $label" else label) }
                                }
                            }
                        }
                        val parsedScheduleTime = runCatching { parseNurvaScheduleTime(scheduleTime) }.getOrNull()
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isBusy && scheduleThemeId.isNotBlank() && scheduleDaysMask in 1..127 &&
                                parsedScheduleTime != null && signedInUserRole in setOf("owner", "admin", "editor"),
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    errorMessage = ""
                                    statusMessage = ""
                                    try {
                                        val (hour, minute) = parseNurvaScheduleTime(scheduleTime)
                                        withContext(Dispatchers.IO) {
                                            repository.saveSharedThemeSchedule(
                                                groupId = selectedGroup.groupId,
                                                scheduleId = null,
                                                themeId = scheduleThemeId,
                                                daysOfWeekMask = scheduleDaysMask,
                                                localHour = hour,
                                                localMinute = minute,
                                                timeZoneId = ZoneId.systemDefault().id,
                                                enabled = true
                                            )
                                        }
                                        statusMessage = "Weekly shared-theme schedule saved. Connected devices will activate it during their next eligible background sync."
                                    } catch (error: Exception) {
                                        errorMessage = error.message ?: "Could not save the theme schedule."
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            }
                        ) { Text("Save weekly schedule") }
                    }
                    if (schedules.isEmpty()) {
                        Text("No weekly theme schedules yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        schedules.forEach { schedule ->
                            val themeName = themes.firstOrNull { it.themeId == schedule.themeId }?.name ?: "Unavailable theme"
                            val nextRun = schedule.nextRunAt?.let { timestamp ->
                                runCatching {
                                    Instant.ofEpochMilli(timestamp)
                                        .atZone(ZoneId.of(schedule.timeZoneId))
                                        .format(DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm"))
                                }.getOrNull()
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(themeName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${nurvaScheduleDaysLabel(schedule.daysOfWeekMask)} · ${"%02d:%02d".format(schedule.localHour, schedule.localMinute)} · ${schedule.timeZoneId}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            if (!schedule.enabled) "Paused" else "Next: ${nextRun ?: "Pending sync"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        enabled = !isBusy && signedInUserRole in setOf("owner", "admin", "editor"),
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                errorMessage = ""
                                                statusMessage = ""
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        repository.saveSharedThemeSchedule(
                                                            groupId = selectedGroup.groupId,
                                                            scheduleId = schedule.scheduleId,
                                                            themeId = schedule.themeId ?: error("This schedule has no theme."),
                                                            daysOfWeekMask = schedule.daysOfWeekMask,
                                                            localHour = schedule.localHour,
                                                            localMinute = schedule.localMinute,
                                                            timeZoneId = schedule.timeZoneId,
                                                            enabled = !schedule.enabled
                                                        )
                                                    }
                                                    statusMessage = if (schedule.enabled) "Schedule paused." else "Schedule enabled."
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not update the schedule."
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        }
                                    ) { Text(if (schedule.enabled) "Pause" else "Enable") }
                                }
                            }
                        }
                    }
                    if (themes.any { it.themeId == selectedGroup.currentThemeId && it.layoutMode == "shared" }) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isBusy,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    errorMessage = ""
                                    statusMessage = ""
                                    try {
                                        val appliedName = withContext(Dispatchers.IO) {
                                            repository.applyActiveSharedTheme(selectedGroup.groupId)
                                        }
                                        statusMessage = "Applied '$appliedName' to this device."
                                    } catch (error: Exception) {
                                        errorMessage = error.message ?: "Could not apply the active shared theme."
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            }
                        ) { Text("Apply active theme to this device") }
                    }
                    // SCHEDULED_SHARED_THEME_CHANGES_END
                    } else {
                    Text("Invitations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { inviteMenuExpanded = true }) { Text("Invite as: ${inviteRole.replaceFirstChar { it.uppercase() }}") }
                        DropdownMenu(expanded = inviteMenuExpanded, onDismissRequest = { inviteMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Editor — can publish and manage themes") }, onClick = { inviteRole = "editor"; inviteMenuExpanded = false })
                            DropdownMenuItem(text = { Text("Viewer — can view and sync") }, onClick = { inviteRole = "viewer"; inviteMenuExpanded = false })
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            enabled = !isBusy && (signedInUserRole == "owner" || signedInUserRole == "admin"),
                            onClick = {
                                scope.launch {
                                    isBusy = true; errorMessage = ""; statusMessage = ""
                                    try {
                                        val invite = withContext(Dispatchers.IO) {
                                            repository.createInvite(selectedGroup.groupId, inviteRole)
                                        }
                                        createdInviteLink = invite.link
                                        createdInviteId = invite.id
                                        invites = withContext(Dispatchers.IO) {
                                            repository.listInvites(selectedGroup.groupId)
                                        }
                                        statusMessage = "Invitation created. It expires in 7 days and allows up to 10 uses."
                                    } catch (error: Exception) { errorMessage = error.message ?: "Could not create invitation." }
                                    finally { isBusy = false }
                                }
                            }
                        ) { Text("Create invite") }
                    }
                    if (createdInviteLink.isNotBlank()) {
                        Text("Share this link with the person joining:", style = MaterialTheme.typography.bodySmall)
                        Text(createdInviteLink, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Nurva invitation", createdInviteLink))
                                    Toast.makeText(context, "Invitation link copied", Toast.LENGTH_SHORT).show()
                                }
                            ) { Text("Copy link") }
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Join my Nurva group")
                                        putExtra(Intent.EXTRA_TEXT, "Join my Nurva group using this invite link:\n$createdInviteLink")
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share Nurva invitation"))
                                }
                            ) { Text("Share invite") }
                        }
                        TextButton(
                            enabled = !isBusy && (signedInUserRole == "owner" || signedInUserRole == "admin"),
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    errorMessage = ""
                                    statusMessage = ""
                                    try {
                                        withContext(Dispatchers.IO) {
                                            repository.revokeInvite(selectedGroup.groupId, createdInviteId)
                                        }
                                        createdInviteLink = ""
                                        createdInviteId = ""
                                        statusMessage = "Invitation revoked."
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: Exception) {
                                        errorMessage = error.message ?: "Could not revoke invitation."
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            }
                        ) { Text("Revoke this invitation", color = MaterialTheme.colorScheme.error) }
                    }
                    if (invites.isNotEmpty()) {
                        Text("Active invitations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        invites.forEach { invite ->
                            val active = invite.revokedAt == null && invite.uses < invite.maxUses && invite.expiresAt.isAfter(Instant.now())
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(invite.role.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (active) "${invite.uses}/${invite.maxUses} uses · expires ${invite.expiresAt.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm"))}"
                                        else if (invite.revokedAt != null) "Revoked"
                                        else if (invite.uses >= invite.maxUses) "Uses exhausted"
                                        else "Expired",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (active) {
                                    TextButton(
                                        enabled = !isBusy,
                                        onClick = {
                                            scope.launch {
                                                isBusy = true
                                                errorMessage = ""
                                                statusMessage = ""
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        repository.revokeInvite(selectedGroup.groupId, invite.id)
                                                    }
                                                    invites = invites.filterNot { it.id == invite.id }
                                                    createdInviteLink = ""
                                                    createdInviteId = ""
                                                    statusMessage = "Invitation revoked."
                                                } catch (error: Exception) {
                                                    errorMessage = error.message ?: "Could not revoke invitation."
                                                } finally {
                                                    isBusy = false
                                                }
                                            }
                                        }
                                    ) { Text("Revoke", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }

                    Text("Members & permissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (members.isEmpty()) Text("No member information is available yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    members.forEach { member ->
                        val canRemove = selectedGroup != null && canRemoveNurvaMember(
                            requesterRole = signedInUserRole,
                            targetRole = member.role,
                            isSelf = member.userId == session?.userId
                        )
                        MemberRow(
                            member = member,
                            canRemove = canRemove,
                            canTransferOwnership = signedInUserRole == "owner" &&
                                member.userId != session?.userId && member.role != "owner",
                            onRemove = { memberToRemove = member },
                            onTransferOwnership = { memberToTransferOwnership = member }
                        )
                    }

                    Text("Registered devices", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (devices.isEmpty()) Text("No active devices are registered yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    devices.forEach { device ->
                        val role = members.firstOrNull { it.userId == device.userId }?.role ?: "member"
                        val canRevokeDevice = device.deviceId != currentDeviceId && when (signedInUserRole) {
                            "owner" -> true
                            "admin" -> role !in setOf("owner", "admin")
                            else -> false
                        }
                        DeviceRow(
                            device = device,
                            currentRevision = selectedGroup.currentRevision,
                            role = role,
                            isThisDevice = device.deviceId == currentDeviceId,
                            canRevoke = canRevokeDevice,
                            onRevoke = {
                                scope.launch {
                                    isBusy = true; errorMessage = ""; statusMessage = ""
                                    try {
                                        val revoked = withContext(Dispatchers.IO) { repository.revokeDevice(selectedGroup.groupId, device.deviceId) }
                                        statusMessage = if (revoked) "Device access revoked." else "That device was already inactive."
                                    } catch (error: Exception) { errorMessage = error.message ?: "Could not revoke device." }
                                    finally { isBusy = false }
                                }
                            }
                        )
                    }
                    Text(
                        "Owner and admin can invite people and revoke other devices. Editors can publish and edit group content. Viewers have read-only access.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    }
                }
            }
        }

        if (session == null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Built for shared screens", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FeatureRow(Icons.Default.ScreenLockLandscape, "Shared lock screens", "Keep a group's lock-screen image consistent across devices.")
                FeatureRow(Icons.Default.GridView, "Multi-device mosaics", "Arrange separate screens as tiles of one larger image.")
                FeatureRow(Icons.Default.Today, "Themes and schedules", "Plan wallpaper collections and when they should change.")
                FeatureRow(Icons.Default.Forum, "Invites and device control", "Share access with roles and revoke devices when needed.")
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onBrowseWallpapers) { Text("Browse wallpapers") }
            }
        }
        Spacer(Modifier.height(8.dp))
        }
    }

    memberToRemove?.let { targetMember ->
        selectedGroup?.let { group ->
            AlertDialog(
                onDismissRequest = { if (!isBusy) memberToRemove = null },
                title = { Text("Remove group member?") },
                text = {
                    Text(
                        "Remove account ${targetMember.userId} from this group? " +
                            "All of this account's registered devices in the group will also be revoked."
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = !isBusy,
                        onClick = {
                            val groupId = group.groupId
                            scope.launch {
                                isBusy = true
                                errorMessage = ""
                                statusMessage = ""
                                try {
                                    val removed = withContext(Dispatchers.IO) {
                                        repository.removeMember(groupId, targetMember.userId)
                                    }
                                    statusMessage = if (removed) {
                                        "Member removed. Their registered devices have been revoked."
                                    } else {
                                        "That member is no longer active in this group."
                                    }
                                    memberToRemove = null
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: "Could not remove the group member."
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isBusy,
                        onClick = { memberToRemove = null }
                    ) { Text("Cancel") }
                }
            )
        }
    }

    memberToTransferOwnership?.let { targetMember ->
        selectedGroup?.let { group ->
            AlertDialog(
                onDismissRequest = { if (!isBusy) memberToTransferOwnership = null },
                title = { Text("Transfer group ownership?") },
                text = {
                    Text(
                        "Make account ${targetMember.userId} the owner of ${group.displayName}? " +
                            "You will become an admin and keep your group access."
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = !isBusy,
                        onClick = {
                            val groupId = group.groupId
                            scope.launch {
                                isBusy = true
                                errorMessage = ""
                                statusMessage = ""
                                try {
                                    withContext(Dispatchers.IO) {
                                        repository.transferGroupOwnership(groupId, targetMember.userId)
                                    }
                                    statusMessage = "Ownership transferred. You are now an admin."
                                    memberToTransferOwnership = null
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: "Could not transfer group ownership."
                                } finally {
                                    isBusy = false
                                }
                            }
                        }
                    ) { Text("Transfer") }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isBusy,
                        onClick = { memberToTransferOwnership = null }
                    ) { Text("Cancel") }
                }
            )
        }
    }

    groupToDelete?.let { targetGroup ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) groupToDelete = null },
            title = { Text("Delete ${targetGroup.displayName}?") },
            text = {
                Text(
                    "This permanently deletes the group, its wallpaper history, themes, schedules, invitations, " +
                        "and registered devices for every member. This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        scope.launch {
                            isBusy = true
                            errorMessage = ""
                            statusMessage = ""
                            try {
                                withContext(Dispatchers.IO) {
                                    repository.deleteGroup(targetGroup.groupId)
                                }
                                if (selectedGroupId == targetGroup.groupId) selectedGroupId = ""
                                createdInviteLink = ""
                                createdInviteId = ""
                                groupToDelete = null
                                statusMessage = "Group and its private wallpaper files were deleted."
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                errorMessage = error.message ?: "Could not delete the group. Retry to resume cleanup."
                            } finally {
                                isBusy = false
                            }
                        }
                    }
                ) { Text("Delete group", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = { groupToDelete = null }
                ) { Text("Cancel") }
            }
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showDeleteAccountDialog = false },
            title = { Text("Delete your Nurva account?") },
            text = {
                Text(
                    "Your account, memberships, registered devices and profile credentials will be deleted. " +
                        "Shared group history remains for other members. Transfer ownership or delete every group you own first."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy && currentPassword.isNotBlank(),
                    onClick = {
                        scope.launch {
                            isBusy = true
                            errorMessage = ""
                            statusMessage = ""
                            try {
                                withContext(Dispatchers.IO) {
                                    repository.deleteAccount(currentPassword)
                                }
                                session = null
                                currentPassword = ""
                                newPassword = ""
                                confirmNewPassword = ""
                                password = ""
                                selectedGroupId = ""
                                createdInviteLink = ""
                                createdInviteId = ""
                                showDeleteAccountDialog = false
                                statusMessage = "Your Nurva account has been deleted."
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                errorMessage = error.message ?: "Could not delete your account."
                            } finally {
                                isBusy = false
                            }
                        }
                    }
                ) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = { showDeleteAccountDialog = false }
                ) { Text("Cancel") }
            }
        )
    }

    if (showMosaicOrderDialog && selectedGroup != null) {
        NurvaMosaicOrderDialog(
            devices = activeDevices,
            initialOrder = mosaicDeviceOrder,
            onDismiss = { showMosaicOrderDialog = false },
            onConfirm = { orderedIds ->
                mosaicDeviceOrder = orderedIds
                showMosaicOrderDialog = false
                publishAsMosaic = true
                wallpaperPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
            }
        )
    }

    if (showMosaicPreviewDialog) {
        val uri = pendingMosaicUri
        if (uri != null) {
            NurvaMosaicPreviewDialog(
                imageUri = uri,
                orderedDeviceNames = mosaicDeviceOrder.mapIndexed { index, id ->
                    mosaicDeviceNames[id] ?: "Device ${index + 1}"
                },
                screenAspectRatio = context.resources.displayMetrics.let { metrics ->
                    metrics.widthPixels.toFloat() / metrics.heightPixels.coerceAtLeast(1)
                },
                onDismiss = {
                    showMosaicPreviewDialog = false
                    pendingMosaicUri = null
                    pendingMosaicGroupId = ""
                },
                onConfirm = {
                    showMosaicPreviewDialog = false
                    pendingMosaicUri = null
                    queueWallpaperUpload(uri, pendingMosaicGroupId, useMosaic = true)
                    pendingMosaicGroupId = ""
                },
            )
        }
    }
}

@Composable
private fun FeedbackMessage(message: String, isError: Boolean) {
    val containerColor = if (isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.secondaryContainer
    val contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Text(
            text = message,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .semantics {
                    liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
            color = contentColor,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun AuthCard(
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    isSignUp: Boolean,
    onToggleMode: () -> Unit,
    enabled: Boolean,
    isBusy: Boolean,
    onSubmit: () -> Unit,
    onForgotPassword: () -> Unit
) {
    SectionCard(title = if (isSignUp) "Create your Nurva account" else "Sign in to Nurva", subtitle = "Your account connects your groups across networks and devices.") {
        OutlinedTextField(value = email, onValueChange = onEmailChange, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password (8+ characters)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true
        )
        Button(modifier = Modifier.fillMaxWidth(), enabled = enabled && !isBusy && email.isNotBlank() && password.length >= 8, onClick = onSubmit) {
            Text(if (isSignUp) "Create account" else "Sign in")
        }
        if (!isSignUp) {
            TextButton(
                enabled = enabled && !isBusy && email.isNotBlank(),
                onClick = onForgotPassword
            ) {
                Text("Forgot password?")
            }
        }
        TextButton(enabled = !isBusy, onClick = onToggleMode) {
            Text(if (isSignUp) "Already have an account? Sign in" else "New to Nurva? Create an account")
        }
    }
}

@Composable
private fun PasswordRecoveryCard(
    email: String,
    onEmailChange: (String) -> Unit,
    code: String,
    onCodeChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    enabled: Boolean,
    isBusy: Boolean,
    onCancel: () -> Unit,
    onResend: () -> Unit,
    onSubmit: () -> Unit
) {
    SectionCard(
        title = "RESET YOUR PASSWORD",
        subtitle = "If the account exists, enter the recovery code sent to your email and choose a new password."
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = onEmailChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Email") },
            singleLine = true
        )
        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Recovery code") },
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("New password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true
        )
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && !isBusy && password.length >= 8,
            onClick = onSubmit
        ) {
            Text("Update password")
        }
        TextButton(enabled = enabled && !isBusy && email.isNotBlank(), onClick = onResend) {
            Text("Send another recovery code")
        }
        TextButton(enabled = !isBusy, onClick = onCancel) {
            Text("Back to sign in")
        }
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun GroupSelector(group: SyncGroupEntity, selected: Boolean, onClick: () -> Unit) {
    val colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(18.dp), colors = colors) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(group.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Wallpaper revision ${group.currentRevision}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Default.Sync, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MemberRow(
    member: SyncGroupMemberEntity,
    canRemove: Boolean,
    canTransferOwnership: Boolean,
    onRemove: () -> Unit,
    onTransferOwnership: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Group member", style = MaterialTheme.typography.bodyMedium)
            Text("Account ID ${member.userId.take(8)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canRemove) {
            TextButton(onClick = onRemove) { Text("Remove") }
        }
        if (canTransferOwnership) {
            TextButton(onClick = onTransferOwnership) { Text("Transfer") }
        }
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(member.role.uppercase(), modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun DeviceSyncPreferences(
    device: SyncDeviceEntity,
    enabled: Boolean,
    onChange: (target: String, mode: String) -> Unit
) {
    var targetExpanded by remember(device.deviceId) { mutableStateOf(false) }
    var modeExpanded by remember(device.deviceId) { mutableStateOf(false) }

    Text("Wallpaper destination", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    OutlinedButton(enabled = enabled, onClick = { targetExpanded = true }) {
        Text(
            when (device.wallpaperTarget) {
                "home" -> "Home screen only"
                "both" -> "Home + lock screens"
                else -> "Lock screen only"
            }
        )
    }
    DropdownMenu(expanded = targetExpanded, onDismissRequest = { targetExpanded = false }) {
        DropdownMenuItem(text = { Text("Lock screen only") }, onClick = {
            targetExpanded = false
            onChange("lock", device.applyMode)
        })
        DropdownMenuItem(text = { Text("Home screen only") }, onClick = {
            targetExpanded = false
            onChange("home", device.applyMode)
        })
        DropdownMenuItem(text = { Text("Home + lock screens") }, onClick = {
            targetExpanded = false
            onChange("both", device.applyMode)
        })
    }

    Text("When a new group wallpaper arrives", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    OutlinedButton(enabled = enabled, onClick = { modeExpanded = true }) {
        Text(if (device.applyMode == "auto") "Apply automatically" else "Ask me before applying")
    }
    DropdownMenu(expanded = modeExpanded, onDismissRequest = { modeExpanded = false }) {
        DropdownMenuItem(text = { Text("Apply automatically") }, onClick = {
            modeExpanded = false
            onChange(device.wallpaperTarget, "auto")
        })
        DropdownMenuItem(text = { Text("Ask me before applying") }, onClick = {
            modeExpanded = false
            onChange(device.wallpaperTarget, "manual")
        })
    }
}

@Composable
private fun DeviceRow(device: SyncDeviceEntity, currentRevision: Long, role: String, isThisDevice: Boolean, canRevoke: Boolean, onRevoke: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(device.displayName, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                if (isThisDevice) Text("This device", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
            }
            Text("${role.replaceFirstChar { it.uppercase() }} · ${device.wallpaperTarget} screen · ${device.applyMode} apply", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val syncStatus = deviceSyncStatusLabel(currentRevision, device.lastAppliedRevision, device.applyMode)
            Text(
                "Sync status: $syncStatus",
                style = MaterialTheme.typography.bodySmall,
                color = if (syncStatus == "Up to date") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (currentRevision > 0L) {
                Text(
                    "Applied revision ${device.lastAppliedRevision} of $currentRevision",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Last check-in: ${deviceLastSeenLabel(device.lastSeenAt, System.currentTimeMillis())}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (canRevoke) TextButton(onClick = onRevoke) { Text("Revoke device access", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, description: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
