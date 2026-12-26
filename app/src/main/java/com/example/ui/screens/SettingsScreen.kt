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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UserPreferences
import com.example.services.MusicCacheState
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassCard
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    musicCacheState: MusicCacheState,
    isMusicPlaying: Boolean,
    isMusicMuted: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onSelectPalette: (Int) -> Unit,
    onToggleMusic: () -> Unit,
    onToggleMusicMute: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onNotify: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    val context = LocalContext.current

    GlassBackdrop(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = adaptive.screenHorizontalPadding,
                    vertical = adaptive.screenVerticalPadding
                )
        ) {
            // Top Glass Header
            GlassCard(
                shape = RoundedCornerShape(adaptive.cardCornerRadius),
                elevation = 8.dp,
                modifier = Modifier
                    .widthIn(max = adaptive.settingsMaxWidth)
                    .fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (adaptive.isTablet) 18.dp else 12.dp,
                            vertical = if (adaptive.isTablet) 12.dp else 10.dp
                        )
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = tokens.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(id = R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(adaptive.sectionSpacing))

            val themeAndPalettes: @Composable () -> Unit = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(adaptive.sectionSpacing),
                    modifier = Modifier.fillMaxWidth()
                ) {
                // 1. Theme Mode (Light / Dark)
                GlassCard(shape = RoundedCornerShape(adaptive.cardCornerRadius), elevation = 8.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(adaptive.settingsSectionPadding)
                    ) {
                        Icon(
                            imageVector = if (preferences.isDarkMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            contentDescription = null,
                            tint = tokens.palette.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مظهر التطبيق",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = if (preferences.isDarkMode) "الوضع الداكن مفعّل" else "الوضع الفاتح مفعّل (الافتراضي)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary
                            )
                        }
                        Switch(
                            checked = preferences.isDarkMode,
                            onCheckedChange = onToggleDarkMode,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = tokens.palette.primary
                            ),
                            modifier = Modifier.testTag("dark_mode_switch")
                        )
                    }
                }

                // 2. 5 Color Palettes (3 colors each, no black, no purple)
                GlassCard(shape = RoundedCornerShape(adaptive.cardCornerRadius), elevation = 8.dp) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(adaptive.settingsSectionPadding)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = tokens.palette.secondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "لوحات الألوان (5 لوحات ثلاثية)",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary
                            )
                        }

                        AppPalettes.forEach { palette ->
                            val selected = palette.index == preferences.paletteIndex
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selected) palette.primary.copy(alpha = 0.14f)
                                        else tokens.glassSurface.copy(alpha = 0.4f)
                                    )
                                    .border(
                                        width = if (selected) 1.8.dp else 1.dp,
                                        color = if (selected) palette.primary else tokens.glassBorderEnd,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onSelectPalette(palette.index) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("palette_option_${palette.index}")
                            ) {
                                // 3-color swatches
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.primary)
                                            .border(1.dp, tokens.glassBorderStart, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.secondary)
                                            .border(1.dp, tokens.glassBorderStart, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(palette.tertiary)
                                            .border(1.dp, tokens.glassBorderStart, CircleShape)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = palette.arabicName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "لوحة مختارة",
                                        tint = palette.primary
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }

            val musicAndSupport: @Composable () -> Unit = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(adaptive.sectionSpacing),
                    modifier = Modifier.fillMaxWidth()
                ) {
                // 3. Background Music Controls & Cache Status
                GlassCard(shape = RoundedCornerShape(adaptive.cardCornerRadius), elevation = 8.dp) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(adaptive.settingsSectionPadding)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = tokens.palette.tertiary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "الموسيقى الخلفية",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tokens.textPrimary
                                )
                                val statusText = when (musicCacheState) {
                                    MusicCacheState.Ready -> "محفوظة محلياً وتعمل دون اتصال بالإنترنت"
                                    MusicCacheState.Checking -> "جارٍ تجهيز الموسيقى للعمل دون اتصال..."
                                    is MusicCacheState.Error -> musicCacheState.message
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (musicCacheState is MusicCacheState.Error) {
                                        tokens.palette.secondary
                                    } else {
                                        tokens.textSecondary
                                    }
                                )
                            }
                            FilledIconButton(
                                onClick = onToggleMusicMute,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = if (isMusicMuted) tokens.palette.secondary else tokens.glassSurfaceElevated,
                                    contentColor = if (isMusicMuted) MaterialTheme.colorScheme.onSecondary else tokens.textPrimary
                                ),
                                modifier = Modifier.testTag("settings_music_mute_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isMusicMuted) Icons.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = if (isMusicMuted) "إلغاء كتم الموسيقى" else "كتم الموسيقى"
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            FilledIconButton(
                                onClick = onToggleMusic,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = tokens.palette.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("settings_music_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isMusicPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isMusicPlaying) "إيقاف الموسيقى" else "تشغيل الموسيقى"
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "مستوى الصوت",
                                tint = tokens.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Slider(
                                value = preferences.musicVolume,
                                onValueChange = onVolumeChange,
                                colors = SliderDefaults.colors(
                                    thumbColor = tokens.palette.primary,
                                    activeTrackColor = tokens.palette.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("music_volume_slider")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${(preferences.musicVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.textPrimary
                            )
                        }
                    }
                }

                // 4. WhatsApp Support & Developer Credit
                GlassCard(shape = RoundedCornerShape(adaptive.cardCornerRadius), elevation = 8.dp) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(adaptive.settingsSectionPadding)
                    ) {
                        Text(
                            text = "التواصل والدعم",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary
                        )
                        Text(
                            text = "تطوير: ${stringResource(id = R.string.developer_name)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary
                        )
                        val whatsappDisplay = stringResource(id = R.string.whatsapp_number_display)
                        val whatsappE164 = stringResource(id = R.string.whatsapp_number_e164)
                        GlassButton(
                            onClick = {
                                val waUri = Uri.parse("https://wa.me/$whatsappE164")
                                val intent = Intent(Intent.ACTION_VIEW, waUri)
                                runCatching {
                                    context.startActivity(intent)
                                }.onFailure {
                                    onNotify("تعذر فتح تطبيق واتساب، الرقم: $whatsappDisplay")
                                }
                            },
                            accentColor = tokens.palette.secondary,
                            secondaryAccent = tokens.palette.tertiary,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("whatsapp_contact_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Chat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${stringResource(id = R.string.whatsapp_contact)} ($whatsappDisplay)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                }
            }

            if (adaptive.settingsUseTwoColumns) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(adaptive.sectionSpacing),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .widthIn(max = adaptive.settingsMaxWidth)
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 28.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) { themeAndPalettes() }
                    Box(modifier = Modifier.weight(1f)) { musicAndSupport() }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(adaptive.sectionSpacing),
                    modifier = Modifier
                        .widthIn(max = adaptive.settingsMaxWidth)
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp)
                ) {
                    themeAndPalettes()
                    musicAndSupport()
                }
            }
        }
    }
}
