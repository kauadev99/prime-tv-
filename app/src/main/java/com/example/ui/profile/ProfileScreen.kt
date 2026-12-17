package com.example.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.ProviderSession
import com.example.domain.model.UserSettings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeStatusPill
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@Composable
fun ProfileScreen(
    session: ProviderSession,
    settings: UserSettings,
    isAdminUser: Boolean,
    historyCount: Int,
    favoritesCount: Int,
    onUpdateSettings: (UserSettings) -> Unit,
    onClearCache: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onLogoutClient: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("profile_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                color = PrimeSurface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, PrimeBorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = PrimeGoldBright, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Usuário ${session.accountNumber}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = PrimeTextPrimary,
                                )
                                Text(
                                    text = session.partnerName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimeTextSecondary,
                                )
                            }
                        }
                        PrimeStatusPill(label = session.accountStatus.uppercase(), color = PrimeSuccess)
                    }

                    InfoRow("Código do Parceiro", session.partnerCode)
                    InfoRow("Validade (fornecedor)", session.expirationDate)
                    InfoRow("Conexões", "${session.activeConnections} / ${session.maxConnections}")
                    InfoRow("Favoritos / Histórico", "$favoritesCount favoritos • $historyCount itens")
                }
            }
        }

        item {
            Surface(
                color = PrimeSurface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, PrimeBorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Configurações do Aplicativo",
                        style = MaterialTheme.typography.titleLarge,
                        color = PrimeTextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reconexão automática", style = MaterialTheme.typography.titleMedium, color = PrimeTextPrimary)
                            Text("Tentar reconectar automaticamente em falhas de transmissão ao vivo.", style = MaterialTheme.typography.bodyMedium, color = PrimeTextSecondary)
                        }
                        Switch(
                            checked = settings.autoReconnect,
                            onCheckedChange = { onUpdateSettings(settings.copy(autoReconnect = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PrimeObsidian, checkedTrackColor = PrimeGoldBright),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Legendas automáticas", style = MaterialTheme.typography.titleMedium, color = PrimeTextPrimary)
                            Text("Ativar faixa de legendas quando disponível no conteúdo.", style = MaterialTheme.typography.bodyMedium, color = PrimeTextSecondary)
                        }
                        Switch(
                            checked = settings.subtitlesEnabled,
                            onCheckedChange = { onUpdateSettings(settings.copy(subtitlesEnabled = it)) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PrimeObsidian, checkedTrackColor = PrimeGoldBright),
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("clear_cache_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = PrimeGoldBright)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Limpar cache e recarregar catálogo", color = PrimeTextPrimary)
                }

                if (isAdminUser) {
                    Button(
                        onClick = onOpenAdminPanel,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("profile_admin_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PrimeGoldBright,
                            contentColor = PrimeObsidian,
                        ),
                    ) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("PAINEL ADMINISTRATIVO PRIME TV +", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = onLogoutClient,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("logout_client_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PrimeError.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimeError),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("SAIR DA CONTA", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = PrimeTextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            color = PrimeTextPrimary,
        )
    }
}
