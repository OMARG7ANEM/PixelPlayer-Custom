package com.pixel.player.presentation.gdrive.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.player.BuildConfig
import com.pixel.player.R
import com.pixel.player.data.gdrive.GDriveConstants
import com.pixel.player.data.gdrive.GDriveRepository
import com.pixel.player.data.preferences.ThemePreferencesRepository
import com.pixel.player.data.preferences.UserPreferencesRepository
import com.pixel.player.presentation.components.ExpressiveBackButton
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.ui.theme.SavedPixelPlayerTheme
import com.pixel.player.ui.theme.appCornerShape
import com.pixel.player.utils.InterfaceScale
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class GDriveLoginUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val initialClientId: String = "",
    val initialClientSecret: String = ""
)

@HiltViewModel
class GDriveLoginViewModel @Inject constructor(
    private val repository: GDriveRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        GDriveLoginUiState(
            initialClientId = repository.savedClientId,
            initialClientSecret = repository.savedClientSecret
        )
    )
    val uiState: StateFlow<GDriveLoginUiState> = _uiState.asStateFlow()

    fun importFromDrivePicker(uris: List<Uri>, onDone: (Int) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, errorMessage = null)
            repository.importDocumentUris(uris).fold(
                onSuccess = { count ->
                    _uiState.value = _uiState.value.copy(isBusy = false)
                    onDone(count)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(isBusy = false, errorMessage = err.message)
                }
            )
        }
    }

    fun addSharedLink(link: String, title: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, errorMessage = null)
            repository.addSharedFileLink(link, title).fold(
                onSuccess = { count ->
                    _uiState.value = _uiState.value.copy(isBusy = false)
                    onDone(count)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(isBusy = false, errorMessage = err.message)
                }
            )
        }
    }

    /**
     * Zero-Play-Services OAuth2 PKCE flow using a temporary loopback HTTP callback (`127.0.0.1`).
     */
    fun startOAuthPkce(
        clientId: String,
        clientSecret: String,
        openBrowser: (Uri) -> Unit,
        onConnected: () -> Unit
    ) {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isBlank() || _uiState.value.isBusy) return

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isBusy = true, errorMessage = null, statusMessage = "Opening Google sign-in…")
            val verifierBytes = ByteArray(32).apply { SecureRandom().nextBytes(this) }
            val codeVerifier = Base64.encodeToString(
                verifierBytes,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val challengeBytes = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            val codeChallenge = Base64.encodeToString(
                challengeBytes,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val expectedState = Base64.encodeToString(
                ByteArray(16).apply { SecureRandom().nextBytes(this) },
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
            val authCodeDeferred = CompletableDeferred<String?>()

            val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
                routing {
                    get("/oauth2callback") {
                        val state = call.request.queryParameters["state"]
                        val code = call.request.queryParameters["code"]
                        if (state == expectedState && !code.isNullOrBlank()) {
                            authCodeDeferred.complete(code)
                            call.respondText(
                                "<html><body style='font-family:sans-serif;text-align:center;padding:48px'><h2>Connected to PixelPlayer!</h2><p>You can return to PixelPlayer now.</p></body></html>",
                                ContentType.Text.Html
                            )
                        } else {
                            authCodeDeferred.complete(null)
                            call.respondText("Authorization cancelled or failed.", ContentType.Text.Plain)
                        }
                    }
                }
            }

            try {
                server.start(wait = false)
                val port = server.engine.resolvedConnectors().first().port
                val redirectUri = "http://127.0.0.1:$port/oauth2callback"
                val authUri = Uri.parse(
                    "${GDriveConstants.AUTH_ENDPOINT}" +
                        "?client_id=${URLEncoder.encode(cleanClientId, "UTF-8")}" +
                        "&redirect_uri=${URLEncoder.encode(redirectUri, "UTF-8")}" +
                        "&response_type=code" +
                        "&scope=${URLEncoder.encode(GDriveConstants.SCOPE_DRIVE_READONLY, "UTF-8")}" +
                        "&code_challenge=${URLEncoder.encode(codeChallenge, "UTF-8")}" +
                        "&code_challenge_method=S256" +
                        "&access_type=offline" +
                        "&prompt=consent" +
                        "&state=${URLEncoder.encode(expectedState, "UTF-8")}"
                )
                launch(Dispatchers.Main) { openBrowser(authUri) }

                val code = withTimeoutOrNull(180_000L) { authCodeDeferred.await() }
                if (code.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        statusMessage = null,
                        errorMessage = "Google sign-in timed out or was cancelled."
                    )
                    return@launch
                }

                val result = repository.completeOAuthPkceSignIn(
                    authCode = code,
                    codeVerifier = codeVerifier,
                    redirectUri = redirectUri,
                    clientId = cleanClientId,
                    clientSecret = clientSecret.trim().takeIf { it.isNotBlank() }
                )
                result.fold(
                    onSuccess = {
                        _uiState.value = _uiState.value.copy(isBusy = false, statusMessage = null)
                        launch(Dispatchers.Main) { onConnected() }
                    },
                    onFailure = { err ->
                        _uiState.value = _uiState.value.copy(
                            isBusy = false,
                            statusMessage = null,
                            errorMessage = err.message ?: "Google sign-in failed"
                        )
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    statusMessage = null,
                    errorMessage = e.message ?: "Failed to start Google sign-in"
                )
            } finally {
                runCatching { server.stop(500, 1000) }
            }
        }
    }
}

@AndroidEntryPoint
class GDriveLoginActivity : ComponentActivity() {
    @Inject
    lateinit var themePreferencesRepository: ThemePreferencesRepository
    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrapActivityContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SavedPixelPlayerTheme(themePreferencesRepository, userPreferencesRepository) {
                GDriveLoginScreen(onClose = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GDriveLoginScreen(
    onClose: () -> Unit,
    viewModel: GDriveLoginViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var sharedLink by rememberSaveable { mutableStateOf("") }
    var sharedTitle by rememberSaveable { mutableStateOf("") }
    var clientId by rememberSaveable { mutableStateOf(state.initialClientId) }
    var clientSecret by rememberSaveable { mutableStateOf(state.initialClientSecret) }
    val hasBuiltInClientId = BuildConfig.GDRIVE_CLIENT_ID.isNotBlank()
    var showAdvancedOAuth by rememberSaveable { mutableStateOf(false) }
    var showSetupGuide by rememberSaveable { mutableStateOf(false) }

    val drivePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFromDrivePicker(uris) { count ->
                Toast.makeText(
                    context,
                    context.getString(R.string.gdrive_toast_imported, count),
                    Toast.LENGTH_SHORT
                ).show()
                onClose()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { ExpressiveBackButton(onClick = onClose) },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gdrive),
                            contentDescription = null,
                            tint = Color(0xFF34A853),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.auth_gdrive_title),
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.errorMessage?.let { err ->
                Surface(
                    shape = appCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // 1. Easiest & Safest: 1-Tap Pick directly from your signed-in Google Drive App
            Card(
                shape = appCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF34A853).copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = Color(0xFF34A853),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.gdrive_badge_easiest_safe),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = RoundedSans,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34A853)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.gdrive_connect_quick_import),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.gdrive_connect_quick_import_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.gdrive_connect_quick_import_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                    Button(
                        onClick = {
                            drivePickerLauncher.launch(
                                arrayOf("audio/*", "application/ogg", "application/octet-stream")
                            )
                        },
                        enabled = !state.isBusy,
                        shape = appCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.gdrive_connect_open_picker), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 2. Direct Shared Google Drive File or Folder Link (Zero Setup)
            Card(
                shape = appCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.gdrive_connect_link_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = sharedLink,
                        onValueChange = { sharedLink = it },
                        label = { Text(stringResource(R.string.gdrive_connect_link_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sharedTitle,
                        onValueChange = { sharedTitle = it },
                        label = { Text(stringResource(R.string.gdrive_connect_link_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            viewModel.addSharedLink(sharedLink, sharedTitle) { count ->
                                Toast.makeText(
                                    context,
                                    if (count > 1) {
                                        context.getString(R.string.gdrive_toast_imported, count)
                                    } else {
                                        context.getString(R.string.gdrive_toast_link_added)
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                                onClose()
                            }
                        },
                        enabled = sharedLink.isNotBlank() && !state.isBusy,
                        shape = appCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.gdrive_connect_link_add), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 3. Full Google Drive Folder Auto-Sync via Private Google OAuth2 (1-Tap when configured)
            Card(
                shape = appCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.gdrive_connect_oauth_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasBuiltInClientId) {
                            stringResource(R.string.gdrive_connect_oauth_ready_desc)
                        } else {
                            stringResource(R.string.gdrive_connect_oauth_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hasBuiltInClientId && !showAdvancedOAuth) {
                        Button(
                            onClick = {
                                viewModel.startOAuthPkce(
                                    clientId = clientId.ifBlank { BuildConfig.GDRIVE_CLIENT_ID },
                                    clientSecret = clientSecret,
                                    openBrowser = { uri ->
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    },
                                    onConnected = {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.gdrive_toast_connected),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onClose()
                                    }
                                )
                            },
                            enabled = !state.isBusy,
                            shape = appCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            if (state.isBusy) {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.gdrive_connect_sign_in_google), fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        TextButton(
                            onClick = { showSetupGuide = !showSetupGuide },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.gdrive_connect_oauth_guide_toggle),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (showSetupGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null
                            )
                        }

                        AnimatedVisibility(visible = showSetupGuide) {
                            Surface(
                                shape = appCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.gdrive_connect_oauth_guide_steps),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_VIEW,
                                                        Uri.parse("https://console.cloud.google.com/apis/credentials")
                                                    )
                                                )
                                            }
                                        },
                                        shape = appCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.gdrive_open_cloud_console))
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = clientId,
                            onValueChange = { clientId = it },
                            label = { Text(stringResource(R.string.gdrive_connect_client_id_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = { Text(stringResource(R.string.gdrive_connect_client_secret_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilledTonalButton(
                            onClick = {
                                viewModel.startOAuthPkce(
                                    clientId = clientId,
                                    clientSecret = clientSecret,
                                    openBrowser = { uri ->
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                    },
                                    onConnected = {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.gdrive_toast_connected),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onClose()
                                    }
                                )
                            },
                            enabled = clientId.isNotBlank() && !state.isBusy,
                            shape = appCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (state.isBusy) {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.gdrive_connect_sign_in_google), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
