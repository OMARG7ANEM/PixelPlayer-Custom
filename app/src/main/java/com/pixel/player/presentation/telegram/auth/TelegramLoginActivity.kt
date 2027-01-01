package com.pixel.player.presentation.telegram.auth

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.player.R
import com.pixel.player.data.preferences.ThemePreferencesRepository
import com.pixel.player.data.preferences.UserPreferencesRepository
import com.pixel.player.data.telegram.TelegramRepository
import com.pixel.player.presentation.components.ExpressiveBackButton
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.ui.theme.SavedPixelPlayerTheme
import com.pixel.player.ui.theme.appCornerShape
import com.pixel.player.utils.InterfaceScale
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

enum class TelegramAuthStep { LOADING, PHONE, CODE, PASSWORD, READY }

data class TelegramLoginUiState(
    val step: TelegramAuthStep = TelegramAuthStep.LOADING,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class TelegramLoginViewModel @Inject constructor(
    private val repository: TelegramRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(TelegramLoginUiState())
    val uiState: StateFlow<TelegramLoginUiState> = _uiState.asStateFlow()

    init {
        repository.acquireSessionLease()
        viewModelScope.launch {
            val started = repository.ensureClientStarted()
            if (!started) {
                _uiState.value = TelegramLoginUiState(
                    step = TelegramAuthStep.PHONE,
                    errorMessage = "Telegram native client unavailable on this device."
                )
            }
        }
        viewModelScope.launch {
            repository.authorizationState.collect { state ->
                val step = when (state) {
                    is TdApi.AuthorizationStateWaitPhoneNumber -> TelegramAuthStep.PHONE
                    is TdApi.AuthorizationStateWaitCode -> TelegramAuthStep.CODE
                    is TdApi.AuthorizationStateWaitPassword -> TelegramAuthStep.PASSWORD
                    is TdApi.AuthorizationStateReady -> {
                        launch { repository.refreshAccountProfile() }
                        TelegramAuthStep.READY
                    }
                    else -> TelegramAuthStep.LOADING
                }
                _uiState.value = _uiState.value.copy(step = step, isSubmitting = false)
            }
        }
        viewModelScope.launch {
            repository.authErrors.collect { err ->
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    errorMessage = err.message.ifBlank { "Telegram error (${err.code})" }
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        repository.releaseSessionLease()
    }

    fun submitPhone(phone: String) {
        if (phone.isBlank() || _uiState.value.isSubmitting) return
        _uiState.value = _uiState.value.copy(isSubmitting = true, errorMessage = null)
        viewModelScope.launch {
            val res = repository.sendPhoneNumberAwait(phone)
            res.onFailure { e ->
                _uiState.value = _uiState.value.copy(isSubmitting = false, errorMessage = e.message)
            }
        }
    }

    fun submitCode(code: String) {
        if (code.isBlank() || _uiState.value.isSubmitting) return
        _uiState.value = _uiState.value.copy(isSubmitting = true, errorMessage = null)
        viewModelScope.launch {
            val res = repository.checkAuthenticationCodeAwait(code)
            res.onFailure { e ->
                _uiState.value = _uiState.value.copy(isSubmitting = false, errorMessage = e.message)
            }
        }
    }

    fun submitPassword(password: String) {
        if (password.isBlank() || _uiState.value.isSubmitting) return
        _uiState.value = _uiState.value.copy(isSubmitting = true, errorMessage = null)
        viewModelScope.launch {
            val res = repository.checkAuthenticationPasswordAwait(password)
            res.onFailure { e ->
                _uiState.value = _uiState.value.copy(isSubmitting = false, errorMessage = e.message)
            }
        }
    }
}

@AndroidEntryPoint
class TelegramLoginActivity : ComponentActivity() {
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
                TelegramLoginScreen(onClose = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TelegramLoginScreen(
    onClose: () -> Unit,
    viewModel: TelegramLoginViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(state.step) {
        if (state.step == TelegramAuthStep.READY) {
            Toast.makeText(context, context.getString(R.string.telegram_login_connected), Toast.LENGTH_SHORT).show()
            onClose()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { ExpressiveBackButton(onClick = onClose) },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_telegram),
                            contentDescription = null,
                            tint = Color(0xFF2AABEE),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.auth_telegram_title),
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = appCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.auth_telegram_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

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

                    when (state.step) {
                        TelegramAuthStep.LOADING -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LoadingIndicator(modifier = Modifier.size(28.dp))
                            }
                        }
                        TelegramAuthStep.PHONE -> {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text(stringResource(R.string.telegram_login_phone_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.submitPhone(phone) },
                                enabled = phone.isNotBlank() && !state.isSubmitting,
                                shape = appCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                if (state.isSubmitting) {
                                    LoadingIndicator(modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.telegram_login_send_code), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        TelegramAuthStep.CODE -> {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it },
                                label = { Text(stringResource(R.string.telegram_login_code_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.submitCode(code) },
                                enabled = code.isNotBlank() && !state.isSubmitting,
                                shape = appCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                if (state.isSubmitting) {
                                    LoadingIndicator(modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.telegram_login_verify), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        TelegramAuthStep.PASSWORD -> {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(stringResource(R.string.telegram_login_password_hint)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.submitPassword(password) },
                                enabled = password.isNotBlank() && !state.isSubmitting,
                                shape = appCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                if (state.isSubmitting) {
                                    LoadingIndicator(modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.telegram_login_sign_in), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        TelegramAuthStep.READY -> {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}
