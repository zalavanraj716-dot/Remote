package com.zalavanraj.remote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                RemoteHomeScreen()
            }
        }
    }
}

@Composable
fun RemoteHomeScreen() {
    var statusText by remember { mutableStateOf("D-pad રિમોટથી કોઈપણ બટન પસંદ કરો") }
    val firstButtonFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        firstButtonFocus.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16))
            .padding(40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Remote TV (v1.0.0)",
            color = Color(0xFF38BDF8),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = statusText,
            color = Color(0xFFCBD5E1),
            fontSize = 18.sp
        )

        Spacer(modifier = Modifier.height(36.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            TvDpadButton(
                label = "Start",
                modifier = Modifier.focusRequester(firstButtonFocus),
                onClick = { statusText = "Start બટન દબાવ્યું (OK)" }
            )
            TvDpadButton(
                label = "Devices",
                onClick = { statusText = "Devices બટન દબાવ્યું (OK)" }
            )
            TvDpadButton(
                label = "Settings",
                onClick = { statusText = "Settings બટન દબાવ્યું (OK)" }
            )
        }
    }
}

@Composable
fun TvDpadButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .scale(if (isFocused) 1.08f else 1.0f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isFocused) Color(0xFF0284C7) else Color(0xFF1E293B))
            .border(
                width = if (isFocused) 3.dp else 1.dp,
                color = if (isFocused) Color.White else Color(0xFF334155),
                shape = RoundedCornerShape(14.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .focusable()
            .padding(horizontal = 32.dp, vertical = 18.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
