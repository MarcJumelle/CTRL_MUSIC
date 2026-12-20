package com.ytm.cmdwidget

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val USER_GUIDE_ASSET = "guide-utilisateur.html"
private const val USER_GUIDE_BASE_URL = "https://local.ctrlmusic/"

/**
 * Visionneuse plein écran hors-ligne du guide utilisateur embarqué (`assets/guide-utilisateur.html`).
 * Le JavaScript local est activé uniquement pour le simulateur et les onglets interactifs du guide,
 * sans accès aux fichiers système ni aux contenus externes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun UserGuideDialog(
    palette: CmdPalette,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val guideHtml by produceState<String?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(USER_GUIDE_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.rootBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.cardSurface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.pill)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    CmdText(
                        text = "● COMMENT ÇA MARCHE",
                        color = palette.cmdGreenText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                CmdPillButton(
                    text = "FERMER ✕",
                    bg = palette.pill,
                    fg = palette.textPrimary,
                    height = 30.dp,
                    horizontalPadding = 10.dp,
                    fontSize = 9.sp,
                    onClick = onDismiss
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border)
            )

            val html = guideHtml
            if (html == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CmdText(
                        text = "Chargement du guide...",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
            } else {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B0C0D)),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.parseColor("#0B0C0D"))
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = false
                                displayZoomControls = false
                                cacheMode = WebSettings.LOAD_NO_CACHE
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString() ?: return true
                                    return !url.startsWith("$USER_GUIDE_BASE_URL#")
                                }
                            }
                            loadDataWithBaseURL(
                                USER_GUIDE_BASE_URL,
                                html,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    },
                    onRelease = { view ->
                        view.stopLoading()
                        view.destroy()
                    }
                )
            }
        }
    }
}

/**
 * Proposition affichée automatiquement une seule fois lors d'une nouvelle installation
 * (jamais lors d'une simple mise à jour de l'APK) pour ouvrir le guide utilisateur hors-ligne.
 */
@Composable
internal fun UserGuidePromptDialog(
    palette: CmdPalette,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.pill)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                CmdText(
                    text = "● NOUVELLE INSTALLATION",
                    color = palette.cmdGreenText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            CmdText(
                text = "Consulter le guide utilisateur ?",
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            CmdText(
                text = "Découvrez en 2 minutes comment ajouter le widget, choisir vos styles et régler vos Inspirations. Le guide reste disponible hors-ligne à tout moment via le bouton « Comment ça marche ».",
                color = palette.textMuted,
                fontSize = 10.sp,
                maxLines = 4
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CmdPillButton(
                    text = "PLUS TARD",
                    bg = palette.pill,
                    fg = palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 36.dp,
                    fontSize = 10.sp,
                    onClick = onDismiss
                )
                CmdPillButton(
                    text = "OUVRIR LE GUIDE",
                    bg = palette.cmdGreen,
                    fg = Color.Black,
                    modifier = Modifier.weight(1.35f),
                    height = 36.dp,
                    fontSize = 10.sp,
                    onClick = onOpenGuide
                )
            }
        }
    }
}
