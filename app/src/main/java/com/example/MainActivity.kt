package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.security.InputValidators
import com.example.core.security.SessionStore
import com.example.data.repository.PartnerRepository
import com.example.data.repository.UserMediaRepository
import com.example.engine.PrimeProviderEngine
import com.example.ui.admin.AdminPanelScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.GoogleAuthGateScreen
import com.example.ui.auth.signOutGoogleAccount
import com.example.ui.login.ClientLoginScreen
import com.example.ui.login.ClientLoginViewModel
import com.example.ui.main.MediaCatalogViewModel
import com.example.ui.main.PrimeMainShell
import com.example.ui.theme.PrimeTvTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            PrimeTvTheme {
                val appContext = LocalContext.current.applicationContext
                val scope = rememberCoroutineScope()

                val partnerRepository = remember { PartnerRepository(appContext) }
                val userMediaRepository = remember { UserMediaRepository(appContext) }
                val sessionStore = remember { SessionStore(appContext) }
                val providerEngine = remember { PrimeProviderEngine() }

                val loginViewModel: ClientLoginViewModel = viewModel(
                    key = "client_login_main",
                    factory = viewModelFactory {
                        initializer {
                            ClientLoginViewModel(
                                partnerRepository = partnerRepository,
                                sessionStore = sessionStore,
                                providerEngine = providerEngine,
                            )
                        }
                    },
                )
                val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()

                var adminAuthUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                var isCheckingAdminPermission by remember { mutableStateOf(false) }
                var isAuthorizedAdmin by remember { mutableStateOf(false) }
                var showAdminPanel by remember { mutableStateOf(false) }

                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        adminAuthUser = auth.currentUser
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose {
                        Firebase.auth.removeAuthStateListener(listener)
                    }
                }

                LaunchedEffect(adminAuthUser?.uid) {
                    if (adminAuthUser == null) {
                        isAuthorizedAdmin = false
                        isCheckingAdminPermission = false
                    } else {
                        isCheckingAdminPermission = true
                        isAuthorizedAdmin = partnerRepository.isCurrentUserAdmin()
                        isCheckingAdminPermission = false
                    }
                    loginViewModel.refreshAdminStatus()
                }

                if (showAdminPanel) {
                    val credentialManager = remember(appContext) { CredentialManager.create(appContext) }
                    val currentAdmin = adminAuthUser
                    if (currentAdmin != null && isAuthorizedAdmin) {
                        val adminViewModel: AdminViewModel = viewModel(
                            key = "admin_${currentAdmin.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    AdminViewModel(
                                        partnerRepository = partnerRepository,
                                        providerEngine = providerEngine,
                                    )
                                }
                            },
                        )
                        AdminPanelScreen(
                            viewModel = adminViewModel,
                            onBack = { showAdminPanel = false },
                            onSignOutAdmin = {
                                signOutGoogleAccount(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onComplete = {
                                        adminAuthUser = null
                                        isAuthorizedAdmin = false
                                        showAdminPanel = false
                                    },
                                )
                            },
                        )
                    } else {
                        GoogleAuthGateScreen(
                            isUnauthorizedAdmin = currentAdmin != null && !isCheckingAdminPermission && !isAuthorizedAdmin,
                            isCheckingPermissions = isCheckingAdminPermission,
                            onAuthSuccess = {
                                adminAuthUser = Firebase.auth.currentUser
                            },
                            onBack = { showAdminPanel = false },
                        )
                    }
                } else {
                    val sessionPair = loginState.activeSession
                    if (sessionPair != null) {
                        val (partner, session) = sessionPair
                        val clientScopeId = remember(session.partnerCode, session.accountNumber) {
                            "client_${InputValidators.sha256Hex("${session.partnerCode}:${session.accountNumber}").take(16)}"
                        }
                        val catalogKey = "catalog_${session.partnerCode}_${session.accountNumber}"
                        val catalogViewModel: MediaCatalogViewModel = viewModel(
                            key = catalogKey,
                            factory = viewModelFactory {
                                initializer {
                                    MediaCatalogViewModel(
                                        currentUserId = clientScopeId,
                                        partner = partner,
                                        session = session,
                                        providerEngine = providerEngine,
                                        userMediaRepository = userMediaRepository,
                                        partnerRepository = partnerRepository,
                                    )
                                }
                            },
                        )
                        PrimeMainShell(
                            viewModel = catalogViewModel,
                            widthSizeClass = windowSizeClass.widthSizeClass,
                            onOpenAdminPanel = { showAdminPanel = true },
                            onLogoutClient = { loginViewModel.logoutClient() },
                        )
                    } else {
                        ClientLoginScreen(
                            uiState = loginState,
                            onPartnerCodeChange = loginViewModel::onPartnerCodeChange,
                            onUsernameChange = loginViewModel::onUsernameChange,
                            onPasswordChange = loginViewModel::onPasswordChange,
                            onTogglePasswordVisibility = loginViewModel::togglePasswordVisibility,
                            onSubmit = loginViewModel::submitLogin,
                            onOpenAdminPanel = { showAdminPanel = true },
                        )
                    }
                }
            }
        }
    }
}
