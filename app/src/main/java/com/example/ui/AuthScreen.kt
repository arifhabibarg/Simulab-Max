package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.data.attemptAutoSignIn
import com.example.data.onGoogleSignInClicked
import com.example.ui.theme.SimulubEmerald
import com.example.ui.theme.SimulubEmeraldDark
import com.example.ui.theme.SimulubEmeraldLight

@Composable
fun AuthScreen(onAuthSuccess: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var isCheckingAutoSignIn by remember { mutableStateOf(true) }
  var isSigningIn by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = {
        isCheckingAutoSignIn = false
        onAuthSuccess()
      },
      onUnauthenticated = {
        isCheckingAutoSignIn = false
      },
      scope = scope,
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(Color(0xFFF3F8F5), Color(0xFFE7F2EC)),
        ),
      )
      .safeDrawingPadding()
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 440.dp),
      shape = RoundedCornerShape(24.dp),
      colors = CardDefaults.cardColors(containerColor = Color.White),
      elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
      Column(
        modifier = Modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(SimulubEmeraldDark),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Bolt,
            contentDescription = "Simulub logo",
            tint = Color(0xFFFFCA28),
            modifier = Modifier.size(40.dp),
          )
        }

        Spacer(Modifier.height(16.dp))

        Text(
          text = "Simulub",
          fontSize = 28.sp,
          fontWeight = FontWeight.Bold,
          color = Color(0xFF1A2024),
        )
        Text(
          text = "Electrical Wiring & Relay Simulator",
          fontSize = 14.sp,
          color = Color(0xFF5F6B72),
          textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(22.dp))

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = SimulubEmeraldLight,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.Email,
                contentDescription = null,
                tint = SimulubEmeraldDark,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = "Email Login Only (No Phone Number)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SimulubEmeraldDark,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.CloudSync,
                contentDescription = null,
                tint = SimulubEmeraldDark,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = "Automatic cloud sync for all your circuits & projects",
                fontSize = 13.sp,
                color = Color(0xFF234D3C),
              )
            }
          }
        }

        Spacer(Modifier.height(24.dp))

        if (isCheckingAutoSignIn) {
          CircularProgressIndicator(
            color = SimulubEmerald,
            modifier = Modifier.size(32.dp),
          )
          Spacer(Modifier.height(10.dp))
          Text(
            text = "Checking email account...",
            fontSize = 13.sp,
            color = Color(0xFF5F6B72),
          )
        } else {
          Button(
            onClick = {
              errorMessage = null
              isSigningIn = true
              onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                  isSigningIn = false
                  onAuthSuccess()
                },
                onAuthError = { msg ->
                  isSigningIn = false
                  errorMessage = msg
                },
                scope = scope,
                onAuthCancelled = {
                  isSigningIn = false
                },
              )
            },
            enabled = !isSigningIn,
            colors = ButtonDefaults.buttonColors(
              containerColor = SimulubEmerald,
              contentColor = Color.White,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp)
              .testTag("google_email_sign_in_button"),
          ) {
            if (isSigningIn) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(22.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text("Signing in...", fontWeight = FontWeight.SemiBold)
            } else {
              Icon(
                imageVector = Icons.Rounded.Email,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = "Sign in with Google Email",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        if (errorMessage != null) {
          Spacer(Modifier.height(12.dp))
          Text(
            text = errorMessage!!,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }
}
