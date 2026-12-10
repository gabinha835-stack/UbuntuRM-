package com.example.ui.interfaces

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.WebInterfaceType
import com.example.ui.theme.CyanBeacon
import com.example.ui.theme.SlateDeep
import com.example.ui.theme.SwatchBtsLilac
import com.example.ui.theme.SwatchBtsPurple
import com.example.ui.theme.SwatchGoogleBlue
import com.example.ui.theme.SwatchGoogleGreen
import com.example.ui.theme.SwatchWinBlue
import com.example.ui.theme.SwatchXboxGray
import com.example.ui.theme.SwatchXboxGreen

@Composable
fun InterfacesScreen(
    viewModel: InterfacesViewModel,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var previewInterface by remember { mutableStateOf<WebInterfaceType?>(null) }
    var showBtsEditor by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "INTERFACES",
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Escolha a aparência HTML5 exibida no navegador ao acessar o servidor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(WebInterfaceType.entries, key = { it.id }) { iface ->
                val isSelected = state.activeInterface == iface
                InterfaceCard(
                    iface = iface,
                    isSelected = isSelected,
                    onSelect = {
                        viewModel.selectInterface(iface) { msg -> onShowMessage(msg) }
                    },
                    onPreview = {
                        if (!state.runtime.isOnline) {
                            viewModel.startServer()
                            onShowMessage("Iniciando servidor para pré-visualização...")
                        }
                        previewInterface = iface
                    },
                    onCustomizeBts = if (iface == WebInterfaceType.BTS_WORLD) {
                        { showBtsEditor = true }
                    } else null
                )
            }
        }
    }

    previewInterface?.let { iface ->
        val port = if (state.runtime.isOnline) state.runtime.activePort else state.port
        val url = "http://127.0.0.1:$port/?ui=${iface.id}"
        WebPreviewDialog(
            title = iface.displayName,
            url = url,
            isOnline = state.runtime.isOnline,
            onDismiss = { previewInterface = null }
        )
    }

    if (showBtsEditor) {
        var title by remember(state.btsConfig) { mutableStateOf(state.btsConfig.heroTitle) }
        var heroMsg by remember(state.btsConfig) { mutableStateOf(state.btsConfig.heroMessage) }
        var surpriseMsg by remember(state.btsConfig) { mutableStateOf(state.btsConfig.surpriseMessage) }
        var trackTitle by remember { mutableStateOf("") }
        var trackUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showBtsEditor = false },
            title = { Text("Personalizar BTS World") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Título da página inicial") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = heroMsg,
                        onValueChange = { heroMsg = it },
                        label = { Text("Mensagem principal") },
                        maxLines = 3
                    )
                    OutlinedTextField(
                        value = surpriseMsg,
                        onValueChange = { surpriseMsg = it },
                        label = { Text("Mensagem da página de surpresas") },
                        maxLines = 3
                    )
                    OutlinedTextField(
                        value = trackTitle,
                        onValueChange = { trackTitle = it },
                        label = { Text("Nova música (título opcional)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = trackUrl,
                        onValueChange = { trackUrl = it },
                        label = { Text("Link externo de áudio (https://...)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveBtsConfig(title, heroMsg, surpriseMsg, trackTitle, trackUrl) { msg ->
                        onShowMessage(msg)
                    }
                    showBtsEditor = false
                }) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBtsEditor = false }) { Text("Cancelar") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterfaceCard(
    iface: WebInterfaceType,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    onCustomizeBts: (() -> Unit)?
) {
    val paletteColors = when (iface) {
        WebInterfaceType.BTS_WORLD -> listOf(SwatchBtsPurple, SwatchBtsLilac)
        WebInterfaceType.WINDOWS_11 -> listOf(SwatchWinBlue, SlateDeep)
        WebInterfaceType.XBOX_360 -> listOf(SwatchXboxGreen, SwatchXboxGray)
        WebInterfaceType.GOOGLE_STYLE -> listOf(SwatchGoogleBlue, SwatchGoogleGreen)
        WebInterfaceType.DEFAULT -> listOf(CyanBeacon, SlateDeep)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.border(
                    width = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(22.dp)
                ) else Modifier
            )
            .testTag("interface_card_${iface.id}"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            // Theme Visual Header Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .background(Brush.horizontalGradient(paletteColors))
            ) {
                if (iface == WebInterfaceType.BTS_WORLD) {
                    Image(
                        painter = painterResource(id = R.drawable.img_bts_hero_banner),
                        contentDescription = "Prévia BTS World",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        paletteColors.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = iface.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                    }
                    if (isSelected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.92f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Selecionada",
                                tint = SlateDeep,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "ATIVA",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateDeep
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = iface.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    iface.highlights.forEach { tag ->
                        AssistChip(
                            onClick = {},
                            label = { Text(tag, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSelect,
                        enabled = !isSelected,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_interface_${iface.id}"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (isSelected) "Em uso" else "Usar Interface")
                    }

                    OutlinedButton(
                        onClick = onPreview,
                        modifier = Modifier.testTag("preview_interface_${iface.id}"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Visualizar")
                    }

                    if (onCustomizeBts != null) {
                        FilledTonalButton(
                            onClick = onCustomizeBts,
                            modifier = Modifier.testTag("customize_bts_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Personalizar BTS World", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPreviewDialog(
    title: String,
    url: String,
    isOnline: Boolean,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Prévia • $title", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Fechar") }
                }

                if (!isOnline) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Aguardando o servidor HTTP ficar ONLINE...")
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                loadUrl(url)
                            }
                        }
                    )
                }
            }
        }
    }
}
