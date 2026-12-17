package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.data.CircuitDocument
import com.example.data.LocalCircuitEntity
import com.example.data.SampleCircuitTemplate
import com.example.data.SampleCircuits
import com.example.data.onGoogleSignInClicked
import com.example.ui.theme.SimulubCanvasBg
import com.example.ui.theme.SimulubEmerald
import com.example.ui.theme.SimulubEmeraldDark
import com.example.ui.theme.SimulubEmeraldLight

@Composable
fun ProjectsHubScreen(
  userEmail: String?,
  autoSyncEnabled: Boolean,
  cloudCircuitsState: CloudCircuitsState,
  localCircuits: List<LocalCircuitEntity>,
  onToggleAutoSync: (Boolean) -> Unit,
  onNewBlankCircuit: () -> Unit,
  onOpenCloudCircuit: (CircuitDocument) -> Unit,
  onDeleteCloudCircuit: (String) -> Unit,
  onOpenLocalCircuit: (LocalCircuitEntity) -> Unit,
  onDeleteLocalCircuit: (String) -> Unit,
  onOpenTemplate: (SampleCircuitTemplate) -> Unit,
  onReturnToWorkbench: () -> Unit,
  onSignInSuccess: () -> Unit,
  onSignOut: () -> Unit,
) {
  BackHandler { onReturnToWorkbench() }

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  var isSigningIn by remember { mutableStateOf(false) }
  var authError by remember { mutableStateOf<String?>(null) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(SimulubCanvasBg)
      .safeDrawingPadding(),
  ) {
    // Header bar
    Surface(
      color = Color.White,
      shadowElevation = 2.dp,
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onReturnToWorkbench) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to workbench")
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Simulub Projects", fontSize = 18.sp, fontWeight = FontWeight.Bold)
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (userEmail != null) Icons.Rounded.CloudDone else Icons.Rounded.PhoneAndroid,
              contentDescription = null,
              tint = if (userEmail != null) SimulubEmerald else Color(0xFF6B7280),
              modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = userEmail ?: "Local Mode (No Sign-In Required)",
              fontSize = 12.sp,
              color = Color(0xFF4B5563),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (userEmail != null) {
          IconButton(
            onClick = onSignOut,
            modifier = Modifier.testTag("sign_out_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.Logout,
              contentDescription = "Sign out",
              tint = Color(0xFF5F6B72),
            )
          }
        }
      }
    }

    LazyColumn(
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      // Optional Email Cloud Sync Card
      item {
        if (userEmail != null) {
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SimulubEmeraldLight),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = SimulubEmeraldDark)
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "Email Cloud Auto-Sync",
                  fontWeight = FontWeight.SemiBold,
                  fontSize = 14.sp,
                  color = SimulubEmeraldDark,
                )
                Text(
                  "Automatically saves edits to $userEmail",
                  fontSize = 12.sp,
                  color = Color(0xFF2B5B46),
                )
              }
              Switch(
                checked = autoSyncEnabled,
                onCheckedChange = onToggleAutoSync,
                colors = SwitchDefaults.colors(
                  checkedThumbColor = Color.White,
                  checkedTrackColor = SimulubEmerald,
                ),
              )
            }
          }
        } else {
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = SimulubEmeraldDark)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    "Email Cloud Sync (Optional)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color(0xFF1F2937),
                  )
                  Text(
                    "Works offline without login. Sign in with Google Email to back up your circuits to your email and continue working later.",
                    fontSize = 12.sp,
                    color = Color(0xFF6B7280),
                  )
                }
              }
              Spacer(Modifier.height(12.dp))
              Button(
                onClick = {
                  authError = null
                  isSigningIn = true
                  onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {
                      isSigningIn = false
                      onSignInSuccess()
                    },
                    onAuthError = { msg ->
                      isSigningIn = false
                      authError = msg
                    },
                    scope = scope,
                    onAuthCancelled = { isSigningIn = false },
                  )
                },
                enabled = !isSigningIn,
                colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(46.dp)
                  .testTag("optional_google_email_sign_in_button"),
              ) {
                if (isSigningIn) {
                  CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                  Icon(Icons.Rounded.Email, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Sign in with Google Email", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
              }
              if (authError != null) {
                Spacer(Modifier.height(6.dp))
                Text(authError!!, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
              }
            }
          }
        }
      }

      // New Circuit Button
      item {
        Button(
          onClick = onNewBlankCircuit,
          colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("new_blank_circuit_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White)
          Spacer(Modifier.width(8.dp))
          Text("Create New Wiring Circuit", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
      }

      // Cloud Synced Circuits Section (only when signed in)
      if (userEmail != null) {
        item {
          Text(
            text = "My Synced Cloud Circuits",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1F2937),
            modifier = Modifier.padding(top = 6.dp),
          )
        }

        when (cloudCircuitsState) {
          CloudCircuitsState.SignedOut -> Unit
          CloudCircuitsState.Loading -> {
            item {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(16.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(color = SimulubEmerald, modifier = Modifier.size(26.dp))
              }
            }
          }
          is CloudCircuitsState.Error -> {
            item {
              Text(
                text = cloudCircuitsState.message,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.error,
              )
            }
          }
          is CloudCircuitsState.Success -> {
            if (cloudCircuitsState.circuits.isEmpty()) {
              item {
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                  Text(
                    text = "No cloud circuits yet. Tap Save on the workbench to sync a circuit to $userEmail.",
                    fontSize = 13.sp,
                    color = Color(0xFF6B7280),
                    modifier = Modifier.padding(16.dp),
                  )
                }
              }
            } else {
              items(cloudCircuitsState.circuits, key = { "cloud_${it.id}" }) { doc ->
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = Color.White),
                  elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenCloudCircuit(doc) },
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(SimulubEmeraldLight),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = SimulubEmeraldDark)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(doc.title.ifBlank { "Untitled Circuit" }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                      Text(
                        "${doc.componentCount} components • ${doc.wireCount} wires • ${doc.toPhaseSystem().badgeLabel}",
                        fontSize = 12.sp,
                        color = Color(0xFF6B7280),
                      )
                    }
                    IconButton(onClick = { onDeleteCloudCircuit(doc.id) }) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete cloud circuit", tint = Color(0xFFD92424))
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Local Device Circuits Section (always available even without login!)
      item {
        Text(
          text = "Saved on This Device",
          fontSize = 15.sp,
          fontWeight = FontWeight.Bold,
          color = Color(0xFF1F2937),
          modifier = Modifier.padding(top = 6.dp),
        )
      }

      if (localCircuits.isEmpty()) {
        item {
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
          ) {
            Text(
              text = "No locally saved circuits yet. Create a circuit and tap Save — works offline without email login!",
              fontSize = 13.sp,
              color = Color(0xFF6B7280),
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      } else {
        items(localCircuits, key = { "local_${it.id}" }) { entity ->
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable { onOpenLocalCircuit(entity) },
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(42.dp)
                  .clip(CircleShape)
                  .background(Color(0xFFECEFF1)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Rounded.ElectricalServices, contentDescription = null, tint = Color(0xFF37474F))
              }
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(entity.title.ifBlank { "Untitled Circuit" }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(
                  "${entity.componentCount} components • ${entity.wireCount} wires • ${entity.toPhaseSystem().badgeLabel}",
                  fontSize = 12.sp,
                  color = Color(0xFF6B7280),
                )
              }
              IconButton(onClick = { onDeleteLocalCircuit(entity.id) }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete local circuit", tint = Color(0xFFD92424))
              }
            }
          }
        }
      }

      // Ready-to-run Sample Circuits Section
      item {
        Text(
          text = "Ready-to-Run Sample Circuits",
          fontSize = 15.sp,
          fontWeight = FontWeight.Bold,
          color = Color(0xFF1F2937),
          modifier = Modifier.padding(top = 10.dp),
        )
      }

      items(SampleCircuits.templates.drop(1), key = { it.id }) { tpl ->
        Card(
          shape = RoundedCornerShape(14.dp),
          colors = CardDefaults.cardColors(containerColor = Color.White),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenTemplate(tpl) },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFFFFF8E1)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFF57F17))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(tpl.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
              Text(tpl.subtitle, fontSize = 12.sp, color = Color(0xFF6B7280))
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Load template", tint = SimulubEmerald)
          }
        }
      }
    }
  }
}
