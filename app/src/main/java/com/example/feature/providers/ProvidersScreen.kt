package com.example.feature.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.LtrBlock
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.components.localizeAiError
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.data.repository.ProviderRepository
import com.example.domain.ai.AiError
import com.example.domain.ai.AiException
import com.example.domain.model.ModelInfo
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import kotlinx.coroutines.launch

@Composable
fun ProvidersScreen(
    providers: List<ProviderConfig>,
    providerRepository: ProviderRepository
) {
    val colors = CorbelThemeTokens.colors
    var expandedId by remember { mutableStateOf(providers.firstOrNull { it.isDefault }?.id ?: providers.firstOrNull()?.id) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.providers_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(6.dp))
                CorbelCard(
                    backgroundColor = colors.surfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.providers_byok_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted
                        )
                    }
                }
            }

            items(providers, key = { it.id }) { config ->
                ProviderConfigCard(
                    config = config,
                    expanded = expandedId == config.id,
                    onToggleExpand = {
                        expandedId = if (expandedId == config.id) null else config.id
                    },
                    providerRepository = providerRepository
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ProviderConfigCard(
    config: ProviderConfig,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    providerRepository: ProviderRepository
) {
    val colors = CorbelThemeTokens.colors
    val scope = rememberCoroutineScope()

    var apiKeyInput by remember(config.id) { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var baseUrlInput by remember(config.id, config.baseUrl) { mutableStateOf(config.baseUrl) }
    var allowHttpLocal by remember(config.id, config.allowHttpLocal) { mutableStateOf(config.allowHttpLocal) }
    var customModelInput by remember(config.id) { mutableStateOf("") }
    var loadedModels by remember(config.id) { mutableStateOf<List<ModelInfo>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusSuccess by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<AiError?>(null) }
    var rawErrorText by remember { mutableStateOf<String?>(null) }

    val connOkFmt = stringResource(R.string.providers_connection_ok)
    val modelsLoadedFmt = stringResource(R.string.providers_models_loaded)
    val keyClearedMsg = stringResource(R.string.providers_key_cleared)
    val keySavedMsg = stringResource(R.string.providers_api_key_saved)

    val displayLabel = when (config.type) {
        ProviderType.ANTHROPIC -> stringResource(R.string.provider_anthropic)
        ProviderType.OPENAI -> stringResource(R.string.provider_openai)
        ProviderType.GEMINI -> stringResource(R.string.provider_gemini)
        ProviderType.OPENAI_COMPATIBLE -> stringResource(R.string.provider_openai_compat)
    }

    CorbelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("provider_card_${config.id}"),
        borderColor = if (config.isDefault) colors.accent.copy(alpha = 0.6f) else colors.border
    ) {
        Column {
            // Header row (clickable to expand/collapse)
            CorbelCard(
                onClick = onToggleExpand,
                backgroundColor = MaterialTheme.colorScheme.surface,
                borderColor = androidx.compose.ui.graphics.Color.Transparent
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = if (config.hasApiKey) colors.success else colors.muted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = displayLabel,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (config.isDefault) {
                                Spacer(Modifier.width(8.dp))
                                StatusBadge(
                                    label = stringResource(R.string.providers_default_badge),
                                    textColor = colors.accent,
                                    backgroundColor = colors.accentSubtle,
                                    borderColor = colors.accent.copy(alpha = 0.35f)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        val subtitle = when {
                            config.selectedModel.isNotBlank() -> config.selectedModel
                            config.hasApiKey -> stringResource(R.string.providers_api_key_saved)
                            else -> stringResource(R.string.status_not_configured)
                        }
                        LtrMonoText(
                            text = subtitle,
                            color = colors.muted,
                            fontSize = 11,
                            maxLines = 1
                        )
                    }
                    StatusBadge(
                        label = if (config.hasApiKey) stringResource(R.string.status_connected) else stringResource(R.string.status_not_configured),
                        textColor = if (config.hasApiKey) colors.success else colors.muted,
                        backgroundColor = if (config.hasApiKey) colors.successSubtle else colors.surfaceElevated,
                        borderColor = if (config.hasApiKey) colors.success.copy(alpha = 0.3f) else colors.border
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(180)),
                exit = shrinkVertically(tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = colors.border)

                    // Base URL (editable for OpenAI-compatible)
                    if (config.type.supportsCustomBaseUrl) {
                        LtrBlock {
                            OutlinedTextField(
                                value = baseUrlInput,
                                onValueChange = { baseUrlInput = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("provider_baseurl_${config.id}"),
                                label = { Text(stringResource(R.string.providers_base_url)) },
                                placeholder = { Text("https://openrouter.ai/api/v1") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.providers_allow_http_local),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.providers_allow_http_note),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = allowHttpLocal,
                                onCheckedChange = { checked ->
                                    allowHttpLocal = checked
                                    scope.launch {
                                        providerRepository.updateConfig(
                                            config.copy(baseUrl = baseUrlInput, allowHttpLocal = checked)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("provider_http_switch_${config.id}")
                            )
                        }
                    }

                    // Encrypted API key input
                    LtrBlock {
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("provider_key_input_${config.id}"),
                            label = {
                                Text(
                                    if (config.hasApiKey) "${stringResource(R.string.providers_api_key)} (${stringResource(R.string.providers_api_key_saved)})"
                                    else stringResource(R.string.providers_api_key)
                                )
                            },
                            placeholder = { Text(stringResource(R.string.providers_api_key_hint)) },
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = null,
                                        tint = colors.muted
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    if (apiKeyInput.isNotBlank()) {
                                        providerRepository.saveApiKey(config.id, apiKeyInput)
                                        apiKeyInput = ""
                                    }
                                    providerRepository.updateConfig(
                                        config.copy(baseUrl = baseUrlInput, allowHttpLocal = allowHttpLocal)
                                    )
                                    statusError = null
                                    rawErrorText = null
                                    statusSuccess = keySavedMsg
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("provider_save_key_${config.id}"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(stringResource(R.string.providers_save_key))
                        }

                        if (config.hasApiKey) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        providerRepository.clearApiKey(config.id)
                                        loadedModels = emptyList()
                                        statusSuccess = keyClearedMsg
                                        statusError = null
                                        rawErrorText = null
                                    }
                                },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colors.border)
                            ) {
                                Text(stringResource(R.string.providers_clear_key), color = colors.danger)
                            }
                        }

                        if (!config.isDefault) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        providerRepository.setDefaultProvider(config.id)
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(stringResource(R.string.providers_set_default), color = colors.accent)
                            }
                        }
                    }

                    // Test connection & Load models
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    statusSuccess = null
                                    statusError = null
                                    rawErrorText = null
                                    val activeCfg = config.copy(baseUrl = baseUrlInput, allowHttpLocal = allowHttpLocal)
                                    providerRepository.updateConfig(activeCfg)
                                    if (apiKeyInput.isNotBlank()) {
                                        providerRepository.saveApiKey(config.id, apiKeyInput)
                                        apiKeyInput = ""
                                    }
                                    providerRepository.testConnection(activeCfg)
                                        .onSuccess { info ->
                                            statusSuccess = String.format(connOkFmt, info.latencyMs)
                                        }
                                        .onFailure { err ->
                                            if (err is AiException) statusError = err.aiError
                                            else rawErrorText = err.message
                                        }
                                    isBusy = false
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("provider_test_${config.id}"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colors.border)
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.providers_test_connection),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    statusSuccess = null
                                    statusError = null
                                    rawErrorText = null
                                    val activeCfg = config.copy(baseUrl = baseUrlInput, allowHttpLocal = allowHttpLocal)
                                    providerRepository.updateConfig(activeCfg)
                                    if (apiKeyInput.isNotBlank()) {
                                        providerRepository.saveApiKey(config.id, apiKeyInput)
                                        apiKeyInput = ""
                                    }
                                    providerRepository.fetchModels(activeCfg)
                                        .onSuccess { list ->
                                            loadedModels = list
                                            statusSuccess = String.format(modelsLoadedFmt, list.size)
                                        }
                                        .onFailure { err ->
                                            if (err is AiException) statusError = err.aiError
                                            else rawErrorText = err.message
                                        }
                                    isBusy = false
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("provider_fetch_models_${config.id}"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colors.border)
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.providers_fetch_models),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Status banners
                    statusSuccess?.let { msg ->
                        CorbelCard(
                            backgroundColor = colors.successSubtle,
                            borderColor = colors.success.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(msg, color = colors.success, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                    val errText = statusError?.let { localizeAiError(it) } ?: rawErrorText
                    errText?.let { msg ->
                        CorbelCard(
                            backgroundColor = colors.dangerSubtle,
                            borderColor = colors.danger.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(msg, color = colors.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }

                    // Custom model ID entry (no hardcoded model IDs)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LtrBlock {
                            OutlinedTextField(
                                value = customModelInput,
                                onValueChange = { customModelInput = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("provider_custom_model_${config.id}"),
                                label = { Text(stringResource(R.string.providers_custom_model)) },
                                placeholder = { Text(stringResource(R.string.providers_custom_model_hint)) },
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                        OutlinedButton(
                            enabled = customModelInput.isNotBlank(),
                            onClick = {
                                val model = customModelInput.trim()
                                scope.launch {
                                    providerRepository.updateConfig(
                                        config.copy(
                                            baseUrl = baseUrlInput,
                                            allowHttpLocal = allowHttpLocal,
                                            selectedModel = model,
                                            customModels = (config.customModels + model).distinct()
                                        )
                                    )
                                    customModelInput = ""
                                }
                            },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colors.border)
                        ) {
                            Text(stringResource(R.string.providers_use_model), color = colors.accent)
                        }
                    }

                    if (config.selectedModel.isNotBlank()) {
                        LtrMonoText(
                            text = stringResource(R.string.providers_selected_model, config.selectedModel),
                            color = colors.accent,
                            fontSize = 11
                        )
                    }

                    // Loaded / saved model picker list
                    val combinedModels = remember(loadedModels, config.customModels) {
                        val fromApi = loadedModels.map { it.id to it.displayName }
                        val existingIds = fromApi.map { it.first }.toSet()
                        fromApi + config.customModels.filter { it !in existingIds }.map { it to it }
                    }
                    if (combinedModels.isEmpty()) {
                        Text(
                            text = stringResource(R.string.providers_no_models),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            combinedModels.take(25).forEach { (id, name) ->
                                val selected = config.selectedModel == id
                                CorbelCard(
                                    onClick = {
                                        scope.launch {
                                            providerRepository.updateConfig(
                                                config.copy(
                                                    baseUrl = baseUrlInput,
                                                    allowHttpLocal = allowHttpLocal,
                                                    selectedModel = id
                                                )
                                            )
                                        }
                                    },
                                    backgroundColor = if (selected) colors.accentSubtle else MaterialTheme.colorScheme.background,
                                    borderColor = if (selected) colors.accent else colors.border,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            LtrMonoText(text = id, fontSize = 12, maxLines = 1)
                                            if (name != id) {
                                                Text(name, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                                            }
                                        }
                                        if (selected) {
                                            Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
