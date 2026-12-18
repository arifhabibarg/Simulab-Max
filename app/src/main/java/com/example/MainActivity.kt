package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.CircuitRepository
import com.example.data.LocalCircuitRepository
import com.example.data.SampleCircuits
import com.example.data.SimulubDatabase
import com.example.data.attemptAutoSignIn
import com.example.data.signOutUser
import com.example.ai.configureAppCheck
import com.example.ui.ProjectsHubScreen
import com.example.ui.ScreenRoute
import com.example.ui.WorkbenchScreen
import com.example.ui.WorkbenchViewModel
import com.example.ui.theme.SimulubTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    setContent {
      SimulubTheme {
        AppContent()
      }
    }
  }
}

@Composable
fun AppContent() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth ->
      currentUser = auth.currentUser
    }
    Firebase.auth.addAuthStateListener(listener)
    onDispose { Firebase.auth.removeAuthStateListener(listener) }
  }

  // Silently restore Google Email session if already authorized, without blocking offline use
  LaunchedEffect(Unit) {
    if (Firebase.auth.currentUser == null) {
      attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
        onUnauthenticated = { /* Stay in local mode seamlessly */ },
        scope = scope,
      )
    }
  }

  val uid = currentUser?.uid
  val email = currentUser?.email
  val displayName = currentUser?.displayName ?: email?.substringBefore('@')
  val sessionKey = uid ?: "local_guest"

  key(sessionKey) {
    SimulubSessionContent(
      currentUserId = uid,
      userEmail = email,
      displayName = displayName,
      onRefreshAuth = { currentUser = Firebase.auth.currentUser },
    )
  }
}

@Composable
private fun SimulubSessionContent(
  currentUserId: String?,
  userEmail: String?,
  displayName: String?,
  onRefreshAuth: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val sessionKey = currentUserId ?: "local_guest"

  val viewModel: WorkbenchViewModel = viewModel(
    key = sessionKey,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        val database = SimulubDatabase.getInstance(app)
        val localDao = database.localCircuitDao()
        val customDao = database.customComponentDao()
        WorkbenchViewModel(
          cloudRepository = CircuitRepository(db),
          localRepository = LocalCircuitRepository(localDao, customDao),
          currentUserId = currentUserId,
          userEmail = userEmail,
          displayName = displayName,
        )
      }
    },
  )

  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val aiState by viewModel.aiState.collectAsStateWithLifecycle()
  val cloudCircuitsState by viewModel.cloudCircuitsState.collectAsStateWithLifecycle()
  val localCircuits by viewModel.localCircuitsState.collectAsStateWithLifecycle()

  when (state.currentScreen) {
    ScreenRoute.WORKBENCH -> {
      WorkbenchScreen(
        state = state,
        aiState = aiState,
        userEmail = userEmail,
        onBackToProjects = { viewModel.navigateTo(ScreenRoute.PROJECTS) },
        onTogglePhaseSystem = viewModel::togglePhaseSystem,
        onSelectWireColor = viewModel::selectWireColor,
        onAddCustomWireColor = viewModel::addCustomWireColor,
        onAddComponent = { type, x, y ->
          viewModel.addComponent(type, preferredX = x, preferredY = y)
        },
        onAddCustomComponent = { def, x, y ->
          viewModel.addCustomComponent(def, preferredX = x, preferredY = y)
        },
        onAnalyzeComponentPhoto = viewModel::analyzeComponentPhoto,
        onManualSetupCustomComponent = viewModel::startManualCustomComponent,
        onBlankManualCustomComponent = viewModel::startBlankManualCustomComponent,
        onSaveCustomComponent = { bitmap, draft, x, y ->
          viewModel.saveAndPlaceCustomComponent(context, bitmap, draft, preferredX = x, preferredY = y)
        },
        onEditCustomComponentDef = viewModel::startEditCustomComponent,
        onDeleteCustomComponentDef = viewModel::deleteCustomComponentDef,
        onResetAiAnalyzer = viewModel::resetAiAnalyzer,
        onMoveComponent = viewModel::moveComponent,
        onDragComponentEnd = viewModel::onComponentDragEnd,
        onSelectComponent = viewModel::selectComponent,
        onSelectWire = viewModel::selectWire,
        onRotateComponent = viewModel::rotateComponent,
        onUpdateComponentMeta = viewModel::updateComponentMeta,
        onDeleteComponent = viewModel::deleteComponent,
        onAddWire = viewModel::addWire,
        onCreateDraftStub = viewModel::createDraftStub,
        onExtendDraftStub = viewModel::extendDraftStub,
        onCompleteDraftStubToTerminal = viewModel::completeDraftStubToTerminal,
        onMergeDraftStubs = viewModel::mergeDraftStubs,
        onSelectDraftStub = viewModel::selectDraftStub,
        onDeleteDraftStub = viewModel::deleteDraftStub,
        onUpdateWireWaypoints = viewModel::updateWireWaypoints,
        onAutoArrangeWire = viewModel::autoArrangeWire,
        onAutoArrangeAllWires = viewModel::autoArrangeAllWires,
        onDeleteWire = viewModel::deleteWire,
        onRecolorWire = viewModel::recolorWire,
        onToggleRun = viewModel::toggleRunSimulation,
        onInteractComponent = viewModel::interactWithComponent,
        onSetMomentaryPressed = viewModel::setMomentaryPressed,
        onResetTrips = viewModel::resetAllTrips,
        onSaveCircuit = viewModel::saveCircuitNow,
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
        onClearCanvas = viewModel::clearCanvas,
        onToggleSound = viewModel::toggleSound,
        onDismissTutorial = viewModel::dismissTutorialBanner,
        onConsumeStatusMessage = viewModel::consumeStatusMessage,
      )
    }

    ScreenRoute.PROJECTS -> {
      ProjectsHubScreen(
        userEmail = userEmail,
        autoSyncEnabled = state.autoSyncEnabled,
        cloudCircuitsState = cloudCircuitsState,
        localCircuits = localCircuits,
        onToggleAutoSync = viewModel::toggleAutoSync,
        onNewBlankCircuit = { viewModel.loadTemplate(SampleCircuits.templates.first()) },
        onOpenCloudCircuit = viewModel::openCloudCircuit,
        onDeleteCloudCircuit = viewModel::deleteCloudCircuit,
        onOpenLocalCircuit = viewModel::openLocalCircuit,
        onDeleteLocalCircuit = viewModel::deleteLocalCircuit,
        onOpenTemplate = viewModel::loadTemplate,
        onReturnToWorkbench = { viewModel.navigateTo(ScreenRoute.WORKBENCH) },
        onSignInSuccess = onRefreshAuth,
        onSignOut = {
          signOutUser(
            credentialManager = credentialManager,
            scope = scope,
          )
        },
      )
    }
  }
}
