package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import com.example.domain.model.IntegrationDiagnosticStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeInfo
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeStatusPill
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary
import com.example.ui.theme.PrimeWarning

@Composable
fun IntegrationTesterDialog(
    tester: IntegrationTesterState,
    onCredentialsChange: (String, String) -> Unit,
    onRunTest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val partner = tester.partner ?: return
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PrimeGoldBright,
        unfocusedBorderColor = PrimeBorderSubtle,
        focusedContainerColor = PrimeSurfaceElevated,
        unfocusedContainerColor = PrimeSurfaceElevated,
        focusedLabelColor = PrimeGoldBright,
        unfocusedLabelColor = PrimeTextSecondary,
        focusedTextColor = PrimeTextPrimary,
        unfocusedTextColor = PrimeTextPrimary,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 740.dp),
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
                            text = "Teste de Integração",
                            style = MaterialTheme.typography.titleLarge,
                            color = PrimeTextPrimary,
                        )
                        Text(
                            text = "${partner.tradeName.ifBlank { partner.partnerName }} • ${partner.apiTypeEnum.displayName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrimeGoldBright,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar teste", tint = PrimeTextSecondary)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = PrimeBorderSubtle)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Informe credenciais numéricas de teste do fornecedor (opcional para checagem de conectividade):",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrimeTextSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = tester.testUsername,
                            onValueChange = { onCredentialsChange(it, tester.testPassword) },
                            label = { Text("Usuário teste") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f).testTag("tester_username_input"),
                        )
                        OutlinedTextField(
                            value = tester.testPassword,
                            onValueChange = { onCredentialsChange(tester.testUsername, it) },
                            label = { Text("Senha teste") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            colors = fieldColors,
                            modifier = Modifier.weight(1f).testTag("tester_password_input"),
                        )
                    }

                    Button(
                        onClick = onRunTest,
                        enabled = !tester.isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("run_integration_test_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PrimeGoldBright,
                            contentColor = PrimeObsidian,
                        ),
                    ) {
                        if (tester.isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PrimeObsidian, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("EXECUTANDO DIAGNÓSTICO...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("TESTAR INTEGRAÇÃO", fontWeight = FontWeight.Bold)
                        }
                    }

                    val report = tester.report
                    if (report != null) {
                        val badgeColor = when (report.overallStatus) {
                            IntegrationDiagnosticStatus.AUTH_WORKING,
                            IntegrationDiagnosticStatus.CONNECTION_ESTABLISHED,
                            -> PrimeSuccess
                            IntegrationDiagnosticStatus.PARTIALLY_FUNCTIONAL -> PrimeWarning
                            else -> PrimeError
                        }

                        Surface(
                            color = PrimeSurfaceElevated,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PrimeStatusPill(label = report.overallStatus.label, color = badgeColor)
                                    Text(
                                        text = "${report.totalLatencyMs} ms",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = PrimeTextSecondary,
                                    )
                                }
                                Text(
                                    text = report.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimeTextPrimary,
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    MetricChip("Canais", report.channelsCount.toString(), Modifier.weight(1f))
                                    MetricChip("Filmes", report.moviesCount.toString(), Modifier.weight(1f))
                                    MetricChip("Séries", report.seriesCount.toString(), Modifier.weight(1f))
                                    MetricChip("EPG", if (report.epgAvailable) "Sim" else "Não", Modifier.weight(1f))
                                }
                            }
                        }

                        report.steps.forEach { step ->
                            Surface(
                                color = PrimeSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PrimeBorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = if (step.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (step.passed) PrimeSuccess else PrimeError,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(step.name, style = MaterialTheme.typography.titleSmall, color = PrimeTextPrimary)
                                        Text("${step.statusLabel} — ${step.detail}", style = MaterialTheme.typography.bodySmall, color = PrimeTextSecondary)
                                    }
                                    if (step.latencyMs > 0) {
                                        Text(
                                            text = "${step.latencyMs}ms",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = PrimeInfo,
                                        )
                                    }
                                }
                            }
                        }

                        if (report.technicalLog.isNotBlank()) {
                            Surface(
                                color = PrimeObsidian,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PrimeBorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Log técnico: ${report.technicalLog}",
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = PrimeTextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = PrimeSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, PrimeBorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = PrimeGoldBright,
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = PrimeTextSecondary)
        }
    }
}
