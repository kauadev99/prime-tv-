package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.AuthLog
import com.example.domain.model.Partner
import com.example.domain.model.PartnerStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeGoldContainer
import com.example.ui.theme.PrimeInfo
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeStatusPill
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeSurfaceElevated
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary
import com.example.ui.theme.PrimeWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onSignOutAdmin: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val partners by viewModel.partners.collectAsStateWithLifecycle()
    val logs by viewModel.authLogs.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissFeedback()
        }
    }

    val filteredPartners = remember(partners, uiState.searchQuery, uiState.statusFilter, uiState.apiTypeFilter) {
        partners.filter { p ->
            val q = uiState.searchQuery.trim()
            val matchesQ = q.isEmpty() ||
                p.partnerCode.contains(q, ignoreCase = true) ||
                p.partnerName.contains(q, ignoreCase = true) ||
                p.tradeName.contains(q, ignoreCase = true) ||
                p.serverHost.contains(q, ignoreCase = true)
            val matchesStatus = uiState.statusFilter == null || p.statusEnum == uiState.statusFilter
            val matchesApi = uiState.apiTypeFilter == null || p.apiTypeEnum == uiState.apiTypeFilter
            matchesQ && matchesStatus && matchesApi
        }
    }

    Scaffold(
        containerColor = PrimeObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Painel Administrativo", style = MaterialTheme.typography.titleLarge, color = PrimeTextPrimary)
                        Text("PRIME TV + Provider Engine", style = MaterialTheme.typography.labelSmall, color = PrimeGoldBright)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = PrimeTextPrimary)
                    }
                },
                actions = {
                    if (onSignOutAdmin != null) {
                        IconButton(
                            onClick = onSignOutAdmin,
                            modifier = Modifier.testTag("admin_logout_action"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Encerrar sessão administrativa",
                                tint = PrimeTextSecondary,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrimeObsidian),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = viewModel::openNewPartnerEditor,
                containerColor = PrimeGoldBright,
                contentColor = PrimeObsidian,
                modifier = Modifier.testTag("add_partner_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Cadastrar parceiro")
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val tabTitles = listOf("Dashboard", "Parceiros (${partners.size})", "Logs (${logs.size})")
            TabRow(
                selectedTabIndex = uiState.selectedTab,
                containerColor = PrimeSurface,
                contentColor = PrimeGoldBright,
                indicator = { positions ->
                    if (uiState.selectedTab < positions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(positions[uiState.selectedTab]),
                            color = PrimeGoldBright,
                        )
                    }
                },
            ) {
                tabTitles.forEachIndexed { idx, title ->
                    Tab(
                        selected = uiState.selectedTab == idx,
                        onClick = { viewModel.selectTab(idx) },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("admin_tab_$idx"),
                    )
                }
            }

            when (uiState.selectedTab) {
                0 -> AdminDashboardTab(metrics = metrics, recentLogs = logs.take(8))
                1 -> AdminPartnersTab(
                    partners = filteredPartners,
                    searchQuery = uiState.searchQuery,
                    statusFilter = uiState.statusFilter,
                    onSearchChange = viewModel::onSearchQueryChange,
                    onStatusFilterChange = viewModel::onStatusFilterChange,
                    onEdit = viewModel::openEditPartnerEditor,
                    onTest = viewModel::openTester,
                    onToggleStatus = viewModel::togglePartnerStatus,
                    onRotateCode = viewModel::rotatePartnerCode,
                    onDelete = viewModel::requestDeletePartner,
                )
                2 -> AdminLogsTab(logs = logs)
            }
        }
    }

    uiState.editor?.let { ed ->
        PartnerFormDialog(
            editor = ed,
            onUpdate = viewModel::updateEditor,
            onSelectApiType = viewModel::onEditorApiTypeSelected,
            onRegenerateCode = viewModel::regeneratePartnerCodeInEditor,
            onOpenTester = viewModel::openTesterFromEditor,
            onSave = viewModel::savePartnerFromEditor,
            onDismiss = viewModel::closeEditor,
        )
    }

    uiState.tester?.let { tester ->
        IntegrationTesterDialog(
            tester = tester,
            onCredentialsChange = viewModel::updateTesterCredentials,
            onRunTest = viewModel::runIntegrationTest,
            onDismiss = viewModel::closeTester,
        )
    }

    uiState.partnerPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDeletePartner,
            containerColor = PrimeSurface,
            title = { Text("Excluir Parceiro", color = PrimeTextPrimary) },
            text = {
                Text(
                    "Remover \"${pending.tradeName}\" (código ${pending.partnerCode})? Clientes deste parceiro perderão acesso imediatamente.",
                    color = PrimeTextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmDeletePartner,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimeError, contentColor = PrimeTextPrimary),
                ) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeletePartner) {
                    Text("Cancelar", color = PrimeTextSecondary)
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminDashboardTab(
    metrics: AdminDashboardMetrics,
    recentLogs: List<AuthLog>,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Parceiros", metrics.totalPartners.toString(), PrimeGoldBright, Modifier.weight(1f))
                KpiCard("Ativos", metrics.activePartners.toString(), PrimeSuccess, Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Inativos", metrics.inactivePartners.toString(), PrimeTextSecondary, Modifier.weight(1f))
                KpiCard("Teste / Erro", metrics.testingOrErrorPartners.toString(), PrimeWarning, Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Auths OK", metrics.authSuccessCount.toString(), PrimeSuccess, Modifier.weight(1f))
                KpiCard("Falhas Auth", metrics.authFailureCount.toString(), PrimeError, Modifier.weight(1f))
            }
        }

        if (metrics.apiBreakdown.isNotEmpty()) {
            item {
                Surface(
                    color = PrimeSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Distribuição por Adaptador / API", style = MaterialTheme.typography.titleMedium, color = PrimeTextPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            metrics.apiBreakdown.forEach { (api, count) ->
                                PrimeStatusPill(label = "${api.displayName}: $count", color = PrimeInfo)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Atividade Recente", style = MaterialTheme.typography.titleMedium, color = PrimeTextPrimary)
        }
        if (recentLogs.isEmpty()) {
            item {
                Text("Nenhum evento de autenticação registrado ainda.", style = MaterialTheme.typography.bodyMedium, color = PrimeTextSecondary)
            }
        } else {
            items(recentLogs) { log -> AuthLogCard(log) }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = PrimeSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, PrimeBorderSubtle),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = PrimeTextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminPartnersTab(
    partners: List<Partner>,
    searchQuery: String,
    statusFilter: PartnerStatus?,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (PartnerStatus?) -> Unit,
    onEdit: (Partner) -> Unit,
    onTest: (Partner) -> Unit,
    onToggleStatus: (Partner) -> Unit,
    onRotateCode: (Partner) -> Unit,
    onDelete: (Partner) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Buscar por código, nome ou host...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = PrimeGoldBright) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PrimeGoldBright,
                    unfocusedBorderColor = PrimeBorderSubtle,
                    focusedContainerColor = PrimeSurfaceElevated,
                    unfocusedContainerColor = PrimeSurfaceElevated,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("admin_search_input"),
            )
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = statusFilter == null,
                    onClick = { onStatusFilterChange(null) },
                    label = { Text("Todos") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimeGoldContainer, selectedLabelColor = PrimeGoldBright),
                )
                PartnerStatus.entries.forEach { st ->
                    FilterChip(
                        selected = statusFilter == st,
                        onClick = { onStatusFilterChange(st) },
                        label = { Text(st.displayName) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimeGoldContainer, selectedLabelColor = PrimeGoldBright),
                    )
                }
            }
        }

        if (partners.isEmpty()) {
            item {
                Surface(
                    color = PrimeSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, PrimeBorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Nenhum parceiro cadastrado. Toque em + para registrar um novo fornecedor.",
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrimeTextSecondary,
                    )
                }
            }
        } else {
            items(partners, key = { it.id }) { partner ->
                PartnerAdminCard(
                    partner = partner,
                    onEdit = { onEdit(partner) },
                    onTest = { onTest(partner) },
                    onToggleStatus = { onToggleStatus(partner) },
                    onRotateCode = { onRotateCode(partner) },
                    onDelete = { onDelete(partner) },
                )
            }
        }
        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartnerAdminCard(
    partner: Partner,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onToggleStatus: () -> Unit,
    onRotateCode: () -> Unit,
    onDelete: () -> Unit,
) {
    val statusColor = when (partner.statusEnum) {
        PartnerStatus.ACTIVE -> PrimeSuccess
        PartnerStatus.INACTIVE -> PrimeTextSecondary
        PartnerStatus.TESTING -> PrimeWarning
        PartnerStatus.ERROR -> PrimeError
    }

    Surface(
        color = PrimeSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, PrimeBorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(partner.tradeName.ifBlank { partner.partnerName }, style = MaterialTheme.typography.titleMedium, color = PrimeTextPrimary)
                    Text("${partner.apiTypeEnum.displayName} • ${partner.serverHost}", style = MaterialTheme.typography.bodySmall, color = PrimeTextSecondary)
                }
                PrimeStatusPill(label = partner.statusEnum.displayName, color = statusColor)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = PrimeGoldContainer,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, PrimeGoldBright.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = "Código ${partner.partnerCode}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = PrimeGoldBright,
                    )
                }
                if (partner.lastTestStatus.isNotBlank()) {
                    Text(
                        text = "Teste: ${partner.lastTestStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimeTextSecondary,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(onClick = onTest, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimeGoldBright)
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Testar", color = PrimeGoldBright)
                }
                OutlinedButton(onClick = onEdit, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Editar")
                }
                OutlinedButton(onClick = onToggleStatus, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(if (partner.statusEnum == PartnerStatus.ACTIVE) "Desativar" else "Ativar")
                }
                OutlinedButton(onClick = onRotateCode, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Novo Código")
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Excluir parceiro", tint = PrimeError)
                }
            }
        }
    }
}

@Composable
private fun AdminLogsTab(logs: List<AuthLog>) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (logs.isEmpty()) {
            item {
                Text("Nenhum log registrado.", style = MaterialTheme.typography.bodyMedium, color = PrimeTextSecondary)
            }
        } else {
            items(logs, key = { it.id }) { log -> AuthLogCard(log) }
        }
    }
}

@Composable
private fun AuthLogCard(log: AuthLog) {
    val color = when (log.outcome) {
        "SUCCESS", "TEST_PASS" -> PrimeSuccess
        "TEST_PARTIAL" -> PrimeWarning
        else -> PrimeError
    }
    Surface(
        color = PrimeSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, PrimeBorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${log.partnerName} (${log.partnerCode})",
                    style = MaterialTheme.typography.titleSmall,
                    color = PrimeTextPrimary,
                )
                PrimeStatusPill(label = log.outcome, color = color)
            }
            Text(log.diagnosticSummary, style = MaterialTheme.typography.bodySmall, color = PrimeTextSecondary)
            Text(
                text = "API: ${log.apiType} • ${log.latencyMs} ms",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = PrimeInfo,
            )
        }
    }
}
