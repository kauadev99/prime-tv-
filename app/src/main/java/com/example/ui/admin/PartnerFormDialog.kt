package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.security.InputValidators
import com.example.domain.model.ApiType
import com.example.domain.model.AuthMethod
import com.example.domain.model.PartnerStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeGoldContainer
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartnerFormDialog(
    editor: PartnerEditorState,
    onUpdate: ((PartnerEditorState) -> PartnerEditorState) -> Unit,
    onSelectApiType: (ApiType) -> Unit,
    onRegenerateCode: () -> Unit,
    onOpenTester: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 760.dp),
            color = PrimeSurface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, PrimeBorderSubtle),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (editor.partnerId.isBlank()) "Novo Parceiro IPTV" else "Editar Parceiro",
                            style = MaterialTheme.typography.titleLarge,
                            color = PrimeTextPrimary,
                        )
                        Text(
                            text = "Configure o adaptador universal sem alterar o aplicativo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrimeTextSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar", tint = PrimeTextSecondary)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = PrimeBorderSubtle)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = editor.partnerCode,
                            onValueChange = { raw ->
                                val digits = InputValidators.filterDigitsOnly(raw, 12)
                                onUpdate { it.copy(partnerCode = digits) }
                            },
                            label = { Text("Código de parceria (numérico)") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f).testTag("admin_partner_code_input"),
                        )
                        OutlinedButton(
                            onClick = onRegenerateCode,
                            modifier = Modifier.height(54.dp),
                            border = BorderStroke(1.dp, PrimeGoldBright.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimeGoldBright),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Gerar")
                        }
                    }

                    OutlinedTextField(
                        value = editor.partnerName,
                        onValueChange = { v -> onUpdate { it.copy(partnerName = v) } },
                        label = { Text("Nome do parceiro / Razão social") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("admin_partner_name_input"),
                    )

                    OutlinedTextField(
                        value = editor.tradeName,
                        onValueChange = { v -> onUpdate { it.copy(tradeName = v) } },
                        label = { Text("Nome comercial exibido no app") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("admin_trade_name_input"),
                    )

                    Text("Tipo de API / Integração", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ApiType.entries.forEach { api ->
                            FilterChip(
                                selected = editor.apiType == api,
                                onClick = { onSelectApiType(api) },
                                label = { Text(api.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PrimeGoldContainer,
                                    selectedLabelColor = PrimeGoldBright,
                                    labelColor = PrimeTextSecondary,
                                ),
                                modifier = Modifier.testTag("api_chip_${api.name}"),
                            )
                        }
                    }
                    Text(
                        text = editor.apiType.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = PrimeTextSecondary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = editor.serverHost,
                            onValueChange = { v -> onUpdate { it.copy(serverHost = v) } },
                            label = { Text("URL / Host HTTPS do servidor") },
                            placeholder = { Text("https://painel.exemplo.com") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(2.2f).testTag("admin_server_host_input"),
                        )
                        OutlinedTextField(
                            value = editor.port,
                            onValueChange = { raw ->
                                onUpdate { it.copy(port = InputValidators.filterDigitsOnly(raw, 5)) }
                            },
                            label = { Text("Porta") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    OutlinedTextField(
                        value = editor.apiPath,
                        onValueChange = { v -> onUpdate { it.copy(apiPath = v) } },
                        label = { Text("Caminho da API (Endpoint base)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text("Método de Autenticação", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AuthMethod.entries.forEach { method ->
                            FilterChip(
                                selected = editor.authMethod == method,
                                onClick = { onUpdate { it.copy(authMethod = method) } },
                                label = { Text(method.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PrimeGoldContainer,
                                    selectedLabelColor = PrimeGoldBright,
                                    labelColor = PrimeTextSecondary,
                                ),
                            )
                        }
                    }

                    Text("Status da Integração", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PartnerStatus.entries.forEach { st ->
                            FilterChip(
                                selected = editor.status == st,
                                onClick = { onUpdate { it.copy(status = st) } },
                                label = { Text(st.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PrimeGoldContainer,
                                    selectedLabelColor = PrimeGoldBright,
                                    labelColor = PrimeTextSecondary,
                                ),
                            )
                        }
                    }

                    // Dynamic API-specific parameters
                    DynamicApiConfigFields(editor = editor, fieldColors = fieldColors, onUpdate = onUpdate)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Credenciais Técnicas / Token do Painel", style = MaterialTheme.typography.titleSmall, color = PrimeTextPrimary)
                            Text("Armazenado de forma isolada em partner_secrets (somente admin).", style = MaterialTheme.typography.bodySmall, color = PrimeTextSecondary)
                        }
                        Switch(
                            checked = editor.requiresTechnicalAuth,
                            onCheckedChange = { checked -> onUpdate { it.copy(requiresTechnicalAuth = checked) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = PrimeObsidian, checkedTrackColor = PrimeGoldBright),
                        )
                    }

                    if (editor.requiresTechnicalAuth) {
                        if (editor.isLoadingSecret) {
                            CircularProgressIndicator(color = PrimeGoldBright, modifier = Modifier.size(22.dp))
                        } else {
                            OutlinedTextField(
                                value = editor.technicalUsername,
                                onValueChange = { v -> onUpdate { it.copy(technicalUsername = v) } },
                                label = { Text("Usuário técnico / Revenda (opcional)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editor.technicalPassword,
                                onValueChange = { v -> onUpdate { it.copy(technicalPassword = v) } },
                                label = { Text("Senha técnica (opcional)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editor.authToken,
                                onValueChange = { v -> onUpdate { it.copy(authToken = v) } },
                                label = { Text("Bearer Token / X-API-Key (opcional)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = editor.ownerUid,
                        onValueChange = { v -> onUpdate { it.copy(ownerUid = v) } },
                        label = { Text("UID do Parceiro no Portal (Expansão multi-tenant - opcional)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!editor.formError.isNullOrBlank()) {
                        Surface(
                            color = PrimeError.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PrimeError.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = editor.formError,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = PrimeError,
                            )
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = PrimeBorderSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenTester,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("editor_test_integration_button"),
                        border = BorderStroke(1.dp, PrimeGoldBright.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimeGoldBright),
                    ) {
                        Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Testar")
                    }
                    Button(
                        onClick = onSave,
                        enabled = !editor.isSaving,
                        modifier = Modifier.weight(1.3f).height(48.dp).testTag("save_partner_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PrimeGoldBright,
                            contentColor = PrimeObsidian,
                        ),
                    ) {
                        if (editor.isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PrimeObsidian, strokeWidth = 2.dp)
                        } else {
                            Text("Salvar Parceiro", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DynamicApiConfigFields(
    editor: PartnerEditorState,
    fieldColors: androidx.compose.material3.TextFieldColors,
    onUpdate: ((PartnerEditorState) -> PartnerEditorState) -> Unit,
) {
    fun setCfg(key: String, value: String) {
        onUpdate { ed -> ed.copy(customConfig = ed.customConfig + (key to value)) }
    }

    when (editor.apiType) {
        ApiType.SIGMA -> {
            Text("Parâmetros Específicos Sigma API", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
            val mode = editor.customConfig["sigmaMode"].orEmpty().ifBlank { "standard" }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == "standard",
                    onClick = { setCfg("sigmaMode", "standard") },
                    label = { Text("Sigma REST (/api/v1)") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimeGoldContainer, selectedLabelColor = PrimeGoldBright),
                )
                FilterChip(
                    selected = mode == "xtream_bridge",
                    onClick = { setCfg("sigmaMode", "xtream_bridge") },
                    label = { Text("Sigma Bridge (player_api)") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimeGoldContainer, selectedLabelColor = PrimeGoldBright),
                )
            }
            OutlinedTextField(
                value = editor.customConfig["sigmaServerId"].orEmpty(),
                onValueChange = { setCfg("sigmaServerId", it) },
                label = { Text("Sigma Server ID (X-Sigma-Server-Id)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            if (mode == "standard") {
                OutlinedTextField(
                    value = editor.customConfig["authEndpoint"].orEmpty(),
                    onValueChange = { setCfg("authEndpoint", it) },
                    label = { Text("Endpoint de Auth Sigma (padrão: /api/v1/auth/login)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editor.customConfig["liveEndpoint"].orEmpty(),
                    onValueChange = { setCfg("liveEndpoint", it) },
                    label = { Text("Endpoint de Canais (padrão: /api/v1/channels)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = editor.customConfig["vodEndpoint"].orEmpty(),
                    onValueChange = { setCfg("vodEndpoint", it) },
                    label = { Text("Endpoint de Filmes (padrão: /api/v1/movies)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        ApiType.M3U, ApiType.M3U8 -> {
            Text("Template de Playlist M3U / M3U8", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
            OutlinedTextField(
                value = editor.customConfig["playlistUrlTemplate"].orEmpty(),
                onValueChange = { setCfg("playlistUrlTemplate", it) },
                label = { Text("URL Template opcional ({username}, {password})") },
                placeholder = { Text("https://cdn.parceiro.com/get.php?username={username}&password={password}") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ApiType.STALKER_MIDDLEWARE, ApiType.MINISTRA_TV, ApiType.MAG_PORTAL -> {
            Text("Configuração Stalker / Ministra / MAG", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
            OutlinedTextField(
                value = editor.customConfig["stalkerMacPrefix"].orEmpty(),
                onValueChange = { setCfg("stalkerMacPrefix", it) },
                label = { Text("Prefixo MAC STB (padrão: 00:1A:79:)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ApiType.CUSTOM_REST, ApiType.PROPRIETARY -> {
            Text("Mapeamento Dinâmico REST / API Própria", style = MaterialTheme.typography.labelLarge, color = PrimeGoldBright)
            OutlinedTextField(
                value = editor.customConfig["httpMethod"].orEmpty(),
                onValueChange = { setCfg("httpMethod", it.uppercase()) },
                label = { Text("Método HTTP Auth (POST ou GET)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.customConfig["authEndpoint"].orEmpty(),
                onValueChange = { setCfg("authEndpoint", it) },
                label = { Text("Endpoint de Autenticação") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.customConfig["liveEndpoint"].orEmpty(),
                onValueChange = { setCfg("liveEndpoint", it) },
                label = { Text("Endpoint de Canais ao Vivo") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.customConfig["vodEndpoint"].orEmpty(),
                onValueChange = { setCfg("vodEndpoint", it) },
                label = { Text("Endpoint de Filmes / VOD") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.customConfig["headersJson"].orEmpty(),
                onValueChange = { setCfg("headersJson", it) },
                label = { Text("Cabeçalhos Customizados (JSON)") },
                placeholder = { Text("{\"X-Client\":\"PrimeTVPlus\"}") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = editor.customConfig["mappingStreamUrl"].orEmpty(),
                onValueChange = { setCfg("mappingStreamUrl", it) },
                label = { Text("Campo JSON da URL do Stream (ex: data.url)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ApiType.XTREAM_CODES -> {
            Text(
                text = "Xtream Codes usa automaticamente /player_api.php e constrói URLs Live, VOD e Séries.",
                style = MaterialTheme.typography.bodySmall,
                color = PrimeTextSecondary,
            )
        }
    }
}
