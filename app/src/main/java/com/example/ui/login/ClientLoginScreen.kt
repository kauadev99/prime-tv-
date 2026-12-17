package com.example.ui.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary
import com.example.ui.theme.PrimeTvLogo

@Composable
fun ClientLoginScreen(
    uiState: ClientLoginUiState,
    onPartnerCodeChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmit: () -> Unit,
    onOpenAdminPanel: () -> Unit,
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PrimeGoldBright,
        unfocusedBorderColor = PrimeBorderSubtle,
        focusedContainerColor = PrimeSurfaceElevated,
        unfocusedContainerColor = PrimeSurfaceElevated,
        focusedLabelColor = PrimeGoldBright,
        unfocusedLabelColor = PrimeTextSecondary,
        focusedTextColor = PrimeTextPrimary,
        unfocusedTextColor = PrimeTextPrimary,
        cursorColor = PrimeGoldBright,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PrimeObsidian),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_prime_hero_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.45f,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            PrimeObsidian.copy(alpha = 0.45f),
                            PrimeObsidian.copy(alpha = 0.88f),
                            PrimeObsidian,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrimeTvLogo(iconSize = 36.dp)
                OutlinedButton(
                    onClick = onOpenAdminPanel,
                    modifier = Modifier.testTag("open_admin_panel_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimeTextSecondary),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = "Acesso Administrativo",
                        modifier = Modifier.size(18.dp),
                        tint = PrimeGoldBright,
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Admin")
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            if (uiState.isRestoringSession) {
                Surface(
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                    color = PrimeSurface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = PrimeGoldBright)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Restaurando sessão segura...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = PrimeTextSecondary,
                        )
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                    color = PrimeSurface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Acesse sua programação",
                                style = MaterialTheme.typography.headlineMedium,
                                color = PrimeTextPrimary,
                            )
                            Text(
                                text = "Informe o código do parceiro e as credenciais numéricas fornecidas pelo seu provedor.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = PrimeTextSecondary,
                            )
                        }

                        // Campo 1: Código do Parceiro (somente números)
                        OutlinedTextField(
                            value = uiState.partnerCode,
                            onValueChange = onPartnerCodeChange,
                            label = { Text("Código do Parceiro") },
                            placeholder = { Text("Digite o código do parceiro.") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Numbers, contentDescription = null, tint = PrimeGoldBright)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("partner_code_input"),
                        )

                        // Campo 2: Usuário (somente números)
                        OutlinedTextField(
                            value = uiState.username,
                            onValueChange = onUsernameChange,
                            label = { Text("Usuário") },
                            placeholder = { Text("Digite seu usuário.") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = PrimeGoldBright)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("client_username_input"),
                        )

                        // Campo 3: Senha (somente números, visualizar/ocultar)
                        OutlinedTextField(
                            value = uiState.password,
                            onValueChange = onPasswordChange,
                            label = { Text("Senha") },
                            placeholder = { Text("Digite sua senha.") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = PrimeGoldBright)
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = onTogglePasswordVisibility,
                                    modifier = Modifier.testTag("toggle_password_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (uiState.passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (uiState.passwordVisible) "Ocultar senha" else "Visualizar senha",
                                        tint = PrimeTextSecondary,
                                    )
                                }
                            },
                            visualTransformation = if (uiState.passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("client_password_input"),
                        )

                        AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
                            Surface(
                                color = PrimeError.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PrimeError.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = uiState.errorMessage.orEmpty(),
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimeError,
                                    textAlign = TextAlign.Start,
                                )
                            }
                        }

                        Button(
                            onClick = onSubmit,
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("login_submit_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrimeGoldBright,
                                contentColor = PrimeObsidian,
                            ),
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = PrimeObsidian,
                                    strokeWidth = 2.5.dp,
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = "CONECTANDO...",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            } else {
                                Text(
                                    text = "CONECTAR",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
