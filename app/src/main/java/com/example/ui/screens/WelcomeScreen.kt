package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens

@Composable
fun WelcomeScreen() {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val emblemScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.85f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "welcome_emblem"
    )

    GlassBackdrop(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = adaptive.screenHorizontalPadding, vertical = 24.dp)
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + slideInVertically { it / 8 }
            ) {
                GlassCard(
                    elevated = true,
                    shape = RoundedCornerShape(adaptive.cardCornerRadius + 4.dp),
                    elevation = 16.dp,
                    modifier = Modifier
                        .widthIn(max = adaptive.welcomeCardMaxWidth)
                        .fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(adaptive.sectionSpacing),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = adaptive.welcomeHorizontalPadding,
                                vertical = adaptive.welcomeVerticalPadding
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_glass_board_icon_1797536950467),
                            contentDescription = stringResource(id = R.string.app_name),
                            modifier = Modifier
                                .size(adaptive.welcomeIconSize)
                                .scale(emblemScale)
                                .clip(RoundedCornerShape(adaptive.cardCornerRadius))
                        )

                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.displaySmall,
                            color = tokens.textPrimary,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = stringResource(id = R.string.welcome_tagline),
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.textSecondary,
                            textAlign = TextAlign.Center
                        )

                        GlassCard(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 16.dp)
                            ) {
                                Text(
                                    text = "تطوير",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.palette.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(id = R.string.developer_name),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tokens.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

