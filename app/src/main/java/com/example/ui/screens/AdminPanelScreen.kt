package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppLanguage
import com.example.data.model.SubscriptionPlan
import com.example.data.model.UserAccount
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.ZeroAiViewModel
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AdminPanelScreen(
    viewModel: ZeroAiViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allUsers by viewModel.adminUsers.collectAsStateWithLifecycle()
    val adminLoading by viewModel.adminLoading.collectAsStateWithLifecycle()
    val adminError by viewModel.adminError.collectAsStateWithLifecycle()
    val lang = settings.language

    var idSearchInput by remember { mutableStateOf("") }
    var selectedUserForEdit by remember { mutableStateOf<UserAccount?>(null) }

    LaunchedEffect(Unit) {
        viewModel.startObservingAdminUsers()
    }

    val paidCount = remember(allUsers) {
        allUsers.count { it.effectivePlan() != SubscriptionPlan.FREE }
    }

    val filteredUsers = remember(allUsers, idSearchInput) {
        val q = idSearchInput.trim().uppercase()
        if (q.isEmpty()) allUsers
        else allUsers.filter {
            it.customId.uppercase().contains(q) ||
                it.email.uppercase().contains(q) ||
                it.displayName.uppercase().contains(q)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Outlined.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (lang) {
                            AppLanguage.KAZAKH -> "Админ панель"
                            AppLanguage.RUSSIAN -> "Админ панель"
                            AppLanguage.ENGLISH -> "Admin Panel"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.startObservingAdminUsers() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Summary metrics
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AdminStatCard(
                        label = when (lang) {
                            AppLanguage.KAZAKH -> "Барлығы"
                            AppLanguage.RUSSIAN -> "Всего"
                            AppLanguage.ENGLISH -> "Total"
                        },
                        value = allUsers.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    AdminStatCard(
                        label = when (lang) {
                            AppLanguage.KAZAKH -> "Ақылы"
                            AppLanguage.RUSSIAN -> "Платные"
                            AppLanguage.ENGLISH -> "Paid"
                        },
                        value = paidCount.toString(),
                        highlight = true,
                        modifier = Modifier.weight(1f)
                    )
                    AdminStatCard(
                        label = when (lang) {
                            AppLanguage.KAZAKH -> "Тегін"
                            AppLanguage.RUSSIAN -> "Бесплатные"
                            AppLanguage.ENGLISH -> "Free"
                        },
                        value = (allUsers.size - paidCount).coerceAtLeast(0).toString(),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Lookup by Special ID (ZR-XXXXXX)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = idSearchInput,
                        onValueChange = { idSearchInput = it },
                        placeholder = {
                            Text(
                                when (lang) {
                                    AppLanguage.KAZAKH -> "Арнайы ID: ZR-123456"
                                    AppLanguage.RUSSIAN -> "Особый ID: ZR-123456"
                                    AppLanguage.ENGLISH -> "Special ID: ZR-123456"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_search_id_input")
                    )
                    Button(
                        onClick = {
                            viewModel.lookupUserByCustomId(idSearchInput) { found ->
                                if (found != null) {
                                    selectedUserForEdit = found
                                }
                            }
                        },
                        enabled = idSearchInput.isNotBlank() && !adminLoading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("admin_lookup_id_button")
                    ) {
                        Text(
                            when (lang) {
                                AppLanguage.KAZAKH -> "Табу"
                                AppLanguage.RUSSIAN -> "Найти"
                                AppLanguage.ENGLISH -> "Find"
                            }
                        )
                    }
                }

                if (!adminError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = adminError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (adminLoading && allUsers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredUsers, key = { it.userId.ifBlank { it.id } }) { account ->
                            AdminUserRow(
                                account = account,
                                lang = lang,
                                onClick = { selectedUserForEdit = account }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedUserForEdit?.let { target ->
        ManageSubscriptionDialog(
            account = target,
            lang = lang,
            onDismiss = { selectedUserForEdit = null },
            onApply = { plan, days, resetUsage ->
                val uid = target.userId.ifBlank { target.id }
                viewModel.adminAssignPlan(uid, plan, days, resetUsage)
                selectedUserForEdit = null
            },
            onResetOnly = {
                val uid = target.userId.ifBlank { target.id }
                viewModel.adminResetUserUsage(uid)
                selectedUserForEdit = null
            }
        )
    }
}

@Composable
private fun AdminStatCard(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.border(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(14.dp)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = if (highlight) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminUserRow(
    account: UserAccount,
    lang: AppLanguage,
    onClick: () -> Unit
) {
    val activePlan = account.effectivePlan()
    val expDate = account.planExpiresAt?.toDate()
    val fmt = remember { SimpleDateFormat("dd.MM.yy", Locale.getDefault()) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = account.customId,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (activePlan == SubscriptionPlan.FREE) MaterialTheme.colorScheme.surfaceContainerHigh
                            else StatusConnected.copy(alpha = 0.2f)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${activePlan.displayName(lang)} ${activePlan.priceKzt}₸",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (activePlan == SubscriptionPlan.FREE) MaterialTheme.colorScheme.onSurfaceVariant
                        else StatusConnected
                    )
                }
            }
            Text(
                text = account.displayName.ifBlank { account.email },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = account.email,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val msgText = if (activePlan.isUnlimitedMessages) "${account.messagesUsed}/∞"
                else "${account.messagesUsed}/${activePlan.messagesLimit}"
                val photoText = if (activePlan.isUnlimitedPhotos) "${account.photosUsed}/∞"
                else "${account.photosUsed}/${activePlan.photosLimit}"
                Text(
                    text = "💬 $msgText  •  📷 $photoText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (expDate != null && account.rawPlan() != SubscriptionPlan.FREE) {
                    Text(
                        text = fmt.format(expDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (account.isPlanExpired()) StatusWarning else StatusConnected
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageSubscriptionDialog(
    account: UserAccount,
    lang: AppLanguage,
    onDismiss: () -> Unit,
    onApply: (SubscriptionPlan, Int, Boolean) -> Unit,
    onResetOnly: () -> Unit
) {
    var selectedPlan by remember { mutableStateOf(account.rawPlan()) }
    var durationDays by remember { mutableIntStateOf(30) }
    var resetUsage by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(account.customId, fontFamily = JetBrainsMonoFontFamily, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = account.displayName.ifBlank { account.email },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when (lang) {
                        AppLanguage.KAZAKH -> "Тарифті таңдау:"
                        AppLanguage.RUSSIAN -> "Выберите тариф:"
                        AppLanguage.ENGLISH -> "Select plan:"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubscriptionPlan.entries.forEach { plan ->
                        FilterChip(
                            selected = selectedPlan == plan,
                            onClick = { selectedPlan = plan },
                            label = { Text("${plan.displayName(lang)} ${plan.priceKzt}₸") }
                        )
                    }
                }

                if (selectedPlan != SubscriptionPlan.FREE) {
                    Text(
                        text = when (lang) {
                            AppLanguage.KAZAKH -> "Мерзімі (күн):"
                            AppLanguage.RUSSIAN -> "Срок (дней):"
                            AppLanguage.ENGLISH -> "Duration (days):"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 90, 365).forEach { days ->
                            FilterChip(
                                selected = durationDays == days,
                                onClick = { durationDays = days },
                                label = { Text("${days}d") }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (lang) {
                            AppLanguage.KAZAKH -> "Лимиттерді нөлдеу"
                            AppLanguage.RUSSIAN -> "Сбросить лимиты"
                            AppLanguage.ENGLISH -> "Reset usage limits"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(checked = resetUsage, onCheckedChange = { resetUsage = it })
                }

                OutlinedButton(
                    onClick = onResetOnly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when (lang) {
                            AppLanguage.KAZAKH -> "Тек лимиттерді нөлдеу"
                            AppLanguage.RUSSIAN -> "Только сбросить лимиты"
                            AppLanguage.ENGLISH -> "Reset limits only"
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(selectedPlan, durationDays, resetUsage) }) {
                Text(
                    when (lang) {
                        AppLanguage.KAZAKH -> "Сақтау"
                        AppLanguage.RUSSIAN -> "Применить"
                        AppLanguage.ENGLISH -> "Apply"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    when (lang) {
                        AppLanguage.KAZAKH -> "Бас тарту"
                        AppLanguage.RUSSIAN -> "Отмена"
                        AppLanguage.ENGLISH -> "Cancel"
                    }
                )
            }
        }
    )
}
