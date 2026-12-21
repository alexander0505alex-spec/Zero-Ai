package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppConstants
import com.example.data.model.AppLanguage
import com.example.data.model.SubscriptionPlan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.ZeroAiViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun SubscriptionScreen(
    viewModel: ZeroAiViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val account by viewModel.userAccount.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdminState.collectAsStateWithLifecycle()
    val lang = settings.language

    var selectedPlanForInquiry by remember { mutableStateOf(SubscriptionPlan.PREMIUM) }
    var copiedId by remember { mutableStateOf(false) }

    LaunchedEffect(copiedId) {
        if (copiedId) {
            delay(1800)
            copiedId = false
        }
    }

    val activePlan = if (isAdmin) SubscriptionPlan.MAX else (account?.effectivePlan() ?: SubscriptionPlan.FREE)
    val specialId = account?.customId.orEmpty().ifBlank { "ZR-..." }
    val msgUsed = account?.messagesUsed?.toInt() ?: 0
    val photoUsed = account?.photosUsed?.toInt() ?: 0

    val title = when (lang) {
        AppLanguage.KAZAKH -> "Подписка және лимиттер"
        AppLanguage.RUSSIAN -> "Подписка и лимиты"
        AppLanguage.ENGLISH -> "Subscription & Limits"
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
                        modifier = Modifier.testTag("subscription_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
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
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Special ID & Current Quota Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Badge,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = when (lang) {
                                        AppLanguage.KAZAKH -> "Сіздің Арнайы ID"
                                        AppLanguage.RUSSIAN -> "Ваш Особый ID"
                                        AppLanguage.ENGLISH -> "Your Special ID"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (activePlan == SubscriptionPlan.FREE)
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                else MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = if (isAdmin) "ADMIN • ${activePlan.displayName(lang)}"
                                    else activePlan.displayName(lang),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (activePlan == SubscriptionPlan.FREE)
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = specialId,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("user_special_id_text")
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(specialId))
                                    copiedId = true
                                    viewModel.showNotice(
                                        when (lang) {
                                            AppLanguage.KAZAKH -> "ID көшірілді: $specialId"
                                            AppLanguage.RUSSIAN -> "ID скопирован: $specialId"
                                            AppLanguage.ENGLISH -> "ID copied: $specialId"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("copy_special_id_button")
                            ) {
                                Icon(
                                    imageVector = if (copiedId) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy ID",
                                    tint = if (copiedId) StatusConnected else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        account?.planExpiresAt?.toDate()?.let { expDate ->
                            if (account?.rawPlan() != SubscriptionPlan.FREE) {
                                val fmt = remember { SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()) }
                                val expired = account?.isPlanExpired() == true
                                Text(
                                    text = if (expired) {
                                        when (lang) {
                                            AppLanguage.KAZAKH -> "Мерзімі аяқталған: ${fmt.format(expDate)}"
                                            AppLanguage.RUSSIAN -> "Истёк: ${fmt.format(expDate)}"
                                            AppLanguage.ENGLISH -> "Expired: ${fmt.format(expDate)}"
                                        }
                                    } else {
                                        when (lang) {
                                            AppLanguage.KAZAKH -> "Дейін белсенді: ${fmt.format(expDate)}"
                                            AppLanguage.RUSSIAN -> "Активна до: ${fmt.format(expDate)}"
                                            AppLanguage.ENGLISH -> "Active until: ${fmt.format(expDate)}"
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (expired) StatusWarning else StatusConnected
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Usage Bars
                        QuotaBar(
                            label = when (lang) {
                                AppLanguage.KAZAKH -> "Сөз / хабарлама лимиті"
                                AppLanguage.RUSSIAN -> "Лимит сообщений"
                                AppLanguage.ENGLISH -> "Message limit"
                            },
                            used = msgUsed,
                            limit = if (isAdmin) -1 else activePlan.messagesLimit,
                            unlimitedLabel = when (lang) {
                                AppLanguage.KAZAKH -> "Шексіз"
                                AppLanguage.RUSSIAN -> "Безлимит"
                                AppLanguage.ENGLISH -> "Unlimited"
                            }
                        )
                        QuotaBar(
                            label = when (lang) {
                                AppLanguage.KAZAKH -> "Фото қабылдау лимиті"
                                AppLanguage.RUSSIAN -> "Лимит фото"
                                AppLanguage.ENGLISH -> "Photo limit"
                            },
                            used = photoUsed,
                            limit = if (isAdmin) -1 else activePlan.photosLimit,
                            unlimitedLabel = when (lang) {
                                AppLanguage.KAZAKH -> "Шексіз"
                                AppLanguage.RUSSIAN -> "Безлимит"
                                AppLanguage.ENGLISH -> "Unlimited"
                            }
                        )
                    }
                }

                // Plans List
                Text(
                    text = when (lang) {
                        AppLanguage.KAZAKH -> "Тарифтер"
                        AppLanguage.RUSSIAN -> "Тарифы"
                        AppLanguage.ENGLISH -> "Plans"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )

                SubscriptionPlan.entries.forEach { plan ->
                    val isCurrent = activePlan == plan && !isAdmin
                    val isSelected = selectedPlanForInquiry == plan
                    PlanCard(
                        plan = plan,
                        lang = lang,
                        isCurrent = isCurrent,
                        isSelected = isSelected && plan != SubscriptionPlan.FREE,
                        onClick = {
                            if (plan != SubscriptionPlan.FREE) {
                                selectedPlanForInquiry = plan
                            }
                        }
                    )
                }

                // Manual Purchase / Contact Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WorkspacePremium,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when (lang) {
                                    AppLanguage.KAZAKH -> "Сатып алу және белсендіру"
                                    AppLanguage.RUSSIAN -> "Покупка и активация"
                                    AppLanguage.ENGLISH -> "Purchase & Activation"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = when (lang) {
                                AppLanguage.KAZAKH -> "Подписка Арнайы ID арқылы қолмен беріледі. Төмендегі нөмірге хабарласып, ID мен таңдаған тарифіңізді (${selectedPlanForInquiry.displayName(lang)} ${selectedPlanForInquiry.priceKzt}₸) жіберіңіз."
                                AppLanguage.RUSSIAN -> "Подписка выдаётся вручную по Особому ID. Свяжитесь по номеру ниже и отправьте свой ID и выбранный тариф (${selectedPlanForInquiry.displayName(lang)} ${selectedPlanForInquiry.priceKzt}₸)."
                                AppLanguage.ENGLISH -> "Subscriptions are activated manually via Special ID. Contact the number below with your ID and chosen plan (${selectedPlanForInquiry.displayName(lang)} ${selectedPlanForInquiry.priceKzt}₸)."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = AppConstants.CONTACT_PHONE,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(AppConstants.CONTACT_PHONE))
                                    viewModel.showNotice("${AppConstants.CONTACT_PHONE} ✓")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy phone",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val msg = when (lang) {
                                        AppLanguage.KAZAKH -> "Сәлеметсіз бе! ZERO AI подписка алғым келеді. Тариф: ${selectedPlanForInquiry.displayName(lang)} (${selectedPlanForInquiry.priceKzt}₸). Менің ID: $specialId"
                                        AppLanguage.RUSSIAN -> "Здравствуйте! Хочу подписку ZERO AI. Тариф: ${selectedPlanForInquiry.displayName(lang)} (${selectedPlanForInquiry.priceKzt}₸). Мой ID: $specialId"
                                        AppLanguage.ENGLISH -> "Hello! I would like a ZERO AI subscription. Plan: ${selectedPlanForInquiry.displayName(lang)} (${selectedPlanForInquiry.priceKzt} KZT). My ID: $specialId"
                                    }
                                    val url = "https://wa.me/${AppConstants.WHATSAPP_DIGITS}?text=${Uri.encode(msg)}"
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("whatsapp_buy_button")
                            ) {
                                Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("WhatsApp")
                            }

                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${AppConstants.CONTACT_PHONE}"))
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("call_buy_button")
                            ) {
                                Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    when (lang) {
                                        AppLanguage.KAZAKH -> "Хабарласу"
                                        AppLanguage.RUSSIAN -> "Позвонить"
                                        AppLanguage.ENGLISH -> "Call"
                                    }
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
private fun QuotaBar(
    label: String,
    used: Int,
    limit: Int,
    unlimitedLabel: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (limit < 0) "$used / ∞ ($unlimitedLabel)" else "$used / $limit",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (limit > 0 && used >= limit) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            )
        }
        val progress = if (limit <= 0) 0f else (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { progress },
            color = if (limit > 0 && used >= limit) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun PlanCard(
    plan: SubscriptionPlan,
    lang: AppLanguage,
    isCurrent: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isCurrent -> StatusConnected
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val quotaText = when (lang) {
        AppLanguage.KAZAKH -> if (plan.isUnlimitedMessages) {
            "Шексіз сөз (хабарлама) • Шексіз фото қабылдау"
        } else {
            "${plan.messagesLimit} сөз (хабарлама) • ${plan.photosLimit} фото қабылдау"
        }
        AppLanguage.RUSSIAN -> if (plan.isUnlimitedMessages) {
            "Безлимит сообщений • Безлимит фото"
        } else {
            "${plan.messagesLimit} сообщений • ${plan.photosLimit} фото"
        }
        AppLanguage.ENGLISH -> if (plan.isUnlimitedMessages) {
            "Unlimited messages • Unlimited photos"
        } else {
            "${plan.messagesLimit} messages • ${plan.photosLimit} photos"
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected || isCurrent) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(enabled = plan != SubscriptionPlan.FREE, onClick = onClick)
            .testTag("plan_card_${plan.key}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = plan.displayName(lang),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(StatusConnected.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = when (lang) {
                                    AppLanguage.KAZAKH -> "Қазіргі"
                                    AppLanguage.RUSSIAN -> "Текущий"
                                    AppLanguage.ENGLISH -> "Current"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusConnected
                            )
                        }
                    }
                }
                Text(
                    text = quotaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${plan.priceKzt}₸",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (plan == SubscriptionPlan.FREE) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
