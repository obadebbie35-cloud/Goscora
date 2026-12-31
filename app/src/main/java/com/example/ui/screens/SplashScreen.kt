package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.GoscoraBrandMark
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyBase
import com.example.ui.theme.NavyDeepest
import com.example.ui.theme.NavyElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onFinished: () -> Unit
) {
    val scale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = tween(420))
        scale.animateTo(1f, animationSpec = tween(520))
        delay(650L)
        onFinished()
    }

    val preview = if (LocalInspectionMode.current) painterResource(R.drawable.img_hero_stadium) else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = R.drawable.img_hero_stadium,
            contentDescription = stringResource(R.string.cd_home_hero),
            placeholder = preview,
            error = preview,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.28f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            NavyDeepest.copy(alpha = 0.72f),
                            NavyBase.copy(alpha = 0.85f),
                            NavyDeepest.copy(alpha = 0.96f)
                        )
                    )
                )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(32.dp)
                .alpha(alpha.value)
                .scale(scale.value)
        ) {
            GoscoraBrandMark(size = 88.dp)
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "GOSCORA",
                style = MaterialTheme.typography.displayLarge.copy(
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 1.sp),
                color = EmeraldBright
            )
            Spacer(modifier = Modifier.height(28.dp))
            LinearProgressIndicator(
                color = EmeraldPrimary,
                trackColor = NavyElevated,
                modifier = Modifier.size(width = 140.dp, height = 3.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Statistical Engine • Groq AI",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}
