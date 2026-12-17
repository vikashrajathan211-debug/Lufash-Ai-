package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.PromptDirectorService
import com.example.app.configureAppCheck
import com.example.brain.AiModelRouter
import com.example.brain.GenerationRequestBuilder
import com.example.brain.HybridBrainOrchestrator
import com.example.brain.MemorySystem
import com.example.brain.PromptIntelligenceAgent
import com.example.brain.QualityEvaluationAgent
import com.example.brain.SceneAndCameraPlanner
import com.example.brain.VisionIntelligenceAgent
import com.example.data.CreationsRepository
import com.example.data.MediaStorageHelper
import com.example.data.SettingsStore
import com.example.engine.ModularVideoEngineRouter
import com.example.gateway.LufashApiGateway
import com.example.model.GenerationJobUiState
import com.example.model.OmniReferenceItem
import com.example.model.VideoModelRegistry
import com.example.model.WorkspaceDraft
import com.example.model.validateGenerationDraft
import com.example.ui.auth.GuestLoginPromptDialog
import com.example.ui.auth.LoginScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.EngineSettingsDialog
import com.example.ui.screens.MyCreationsScreen
import com.example.ui.screens.VideoPreviewScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.CineForgeTheme
import com.example.ui.theme.CineObsidian
import com.example.viewmodel.CreationsUiState
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private object StudioRoutes {
    const val WORKSPACE = "workspace"
    const val CREATIONS = "creations"
    const val PREVIEW = "preview/{creationId}"
    fun preview(creationId: String) = "preview/$creationId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModel creation.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            CineForgeTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var isGuestMode by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                isGuestMode = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    when {
        user != null -> {
            key(user.uid) {
                LufashStudioNav(
                    currentUserId = user.uid,
                    userEmail = user.email,
                    userDisplayName = user.displayName,
                    onSignedOut = { isGuestMode = false }
                )
            }
        }
        isGuestMode -> {
            GuestStudioNav(
                onExitGuest = { isGuestMode = false },
                onAuthSuccess = {
                    isGuestMode = false
                    currentUser = Firebase.auth.currentUser
                }
            )
        }
        else -> {
            LoginScreen(
                onAuthSuccess = {
                    isGuestMode = false
                    currentUser = Firebase.auth.currentUser
                },
                onContinueAsGuest = {
                    isGuestMode = true
                }
            )
        }
    }
}

@Composable
private fun GuestStudioNav(
    onExitGuest: () -> Unit,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var guestDraft by remember { mutableStateOf(WorkspaceDraft()) }
    var guestJobState by remember { mutableStateOf<GenerationJobUiState>(GenerationJobUiState.Idle) }
    var pendingLoginPrompt by remember { mutableStateOf<Pair<String, String>?>(null) }

    Scaffold(
        containerColor = CineObsidian,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = StudioRoutes.WORKSPACE
            ) {
                composable(StudioRoutes.WORKSPACE) {
                    WorkspaceScreen(
                        isGuest = true,
                        userEmail = null,
                        userDisplayName = "Guest",
                        creationsCount = 0,
                        draft = guestDraft,
                        jobState = guestJobState,
                        onSelectMode = { mode ->
                            guestDraft = guestDraft.switchMode(mode)
                            if (guestJobState is GenerationJobUiState.Failed) {
                                guestJobState = GenerationJobUiState.Idle
                            }
                        },
                        onUpdatePrompt = { value ->
                            guestDraft = guestDraft.updateActivePrompt(value)
                            if (guestJobState is GenerationJobUiState.Failed) {
                                guestJobState = GenerationJobUiState.Idle
                            }
                        },
                        onAddOmniReferences = { uris, category ->
                            scope.launch {
                                val added = mutableListOf<OmniReferenceItem>()
                                var lastError: String? = null
                                for (uri in uris) {
                                    MediaStorageHelper.inspectImageAsset(context, uri)
                                        .onSuccess { meta ->
                                            added.add(
                                                OmniReferenceItem(
                                                    uri = meta.uri,
                                                    category = category,
                                                    widthPx = meta.widthPx,
                                                    heightPx = meta.heightPx,
                                                    mimeType = meta.mimeType,
                                                    formatLabel = meta.formatLabel
                                                )
                                            )
                                        }
                                        .onFailure { err ->
                                            lastError = err.localizedMessage
                                        }
                                }
                                if (added.isNotEmpty()) {
                                    val cap = VideoModelRegistry.findById(guestDraft.modelId)
                                        .maxOmniReferences.coerceAtLeast(1)
                                    val activeList = guestDraft.activeReferences
                                    val existing = activeList.map { it.uri }.toSet()
                                    val merged = (activeList + added.filterNot { it.uri in existing })
                                        .take(cap)
                                    guestDraft = guestDraft.updateActiveReferences(merged)
                                    if (guestJobState is GenerationJobUiState.Failed) {
                                        guestJobState = GenerationJobUiState.Idle
                                    }
                                }
                                if (lastError != null) {
                                    snackbarHostState.showSnackbar(lastError.orEmpty())
                                }
                            }
                        },
                        onReplaceOmniReference = { id, uri ->
                            scope.launch {
                                MediaStorageHelper.inspectImageAsset(context, uri)
                                    .onSuccess { meta ->
                                        guestDraft = guestDraft.updateActiveReferences(
                                            guestDraft.activeReferences.map { item ->
                                                if (item.id == id) {
                                                    item.copy(
                                                        uri = meta.uri,
                                                        widthPx = meta.widthPx,
                                                        heightPx = meta.heightPx,
                                                        mimeType = meta.mimeType,
                                                        formatLabel = meta.formatLabel
                                                    )
                                                } else {
                                                    item
                                                }
                                            }
                                        )
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            err.localizedMessage ?: "Unsupported reference image format."
                                        )
                                    }
                            }
                        },
                        onRemoveOmniReference = { id ->
                            guestDraft = guestDraft.updateActiveReferences(
                                guestDraft.activeReferences.filterNot { it.id == id }
                            )
                        },
                        onUpdateOmniCategory = { id, category ->
                            guestDraft = guestDraft.updateActiveReferences(
                                guestDraft.activeReferences.map {
                                    if (it.id == id) it.copy(category = category) else it
                                }
                            )
                        },
                        onUpdateOmniDescription = { id, desc ->
                            guestDraft = guestDraft.updateActiveReferences(
                                guestDraft.activeReferences.map {
                                    if (it.id == id) it.copy(description = desc.take(140)) else it
                                }
                            )
                        },
                        onMoveOmniReference = { fromIndex, toIndex ->
                            val list = guestDraft.activeReferences.toMutableList()
                            if (fromIndex in list.indices && toIndex in list.indices) {
                                val moved = list.removeAt(fromIndex)
                                list.add(toIndex, moved)
                                guestDraft = guestDraft.updateActiveReferences(list)
                            }
                        },
                        onSelectImageToVideo = { uri ->
                            scope.launch {
                                MediaStorageHelper.inspectImageAsset(context, uri)
                                    .onSuccess { meta ->
                                        guestDraft = guestDraft.copy(imageToVideoFrame = meta)
                                        if (guestJobState is GenerationJobUiState.Failed) {
                                            guestJobState = GenerationJobUiState.Idle
                                        }
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            err.localizedMessage ?: "Unsupported image format."
                                        )
                                    }
                            }
                        },
                        onRemoveImageToVideo = {
                            guestDraft = guestDraft.copy(imageToVideoFrame = null)
                        },
                        onSelectFirstFrame = { uri ->
                            scope.launch {
                                MediaStorageHelper.inspectImageAsset(context, uri)
                                    .onSuccess { meta ->
                                        guestDraft = guestDraft.copy(firstFrame = meta)
                                        if (guestJobState is GenerationJobUiState.Failed) {
                                            guestJobState = GenerationJobUiState.Idle
                                        }
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            err.localizedMessage ?: "Unsupported First Frame image."
                                        )
                                    }
                            }
                        },
                        onRemoveFirstFrame = { guestDraft = guestDraft.copy(firstFrame = null) },
                        onSelectLastFrame = { uri ->
                            scope.launch {
                                MediaStorageHelper.inspectImageAsset(context, uri)
                                    .onSuccess { meta ->
                                        guestDraft = guestDraft.copy(lastFrame = meta)
                                        if (guestJobState is GenerationJobUiState.Failed) {
                                            guestJobState = GenerationJobUiState.Idle
                                        }
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            err.localizedMessage ?: "Unsupported Last Frame image."
                                        )
                                    }
                            }
                        },
                        onRemoveLastFrame = { guestDraft = guestDraft.copy(lastFrame = null) },
                        onSetDuration = { sec -> guestDraft = guestDraft.copy(durationSec = sec) },
                        onSetAspectRatio = { ratio -> guestDraft = guestDraft.copy(aspectRatio = ratio) },
                        onSetResolution = { res -> guestDraft = guestDraft.copy(resolution = res) },
                        onSetModelId = { modelId -> guestDraft = guestDraft.coerceToModel(modelId) },
                        onGenerateVideo = {
                            val modelSpec = VideoModelRegistry.findById(guestDraft.modelId)
                            val error = validateGenerationDraft(guestDraft, modelSpec)
                            if (error != null) {
                                guestJobState = GenerationJobUiState.Failed(error)
                            } else {
                                guestJobState = GenerationJobUiState.Idle
                                pendingLoginPrompt = "Generate Video" to
                                    "Video generation is not yet available in Guest preview. Sign in with Google and connect your Lufash 1.0 backend in Settings to submit generation requests."
                            }
                        },
                        onCancelGeneration = {},
                        onClearJobState = { guestJobState = GenerationJobUiState.Idle },
                        onDownloadCreation = {},
                        onRegenerateCreation = {},
                        onToggleSaveCreation = {},
                        onOpenMyCreations = {
                            navController.navigate(StudioRoutes.CREATIONS)
                        },
                        onOpenFullPreview = {
                            pendingLoginPrompt = "Video Preview" to
                                "Sign in with Google to generate and preview AI videos."
                        },
                        onOpenEngineSettings = {
                            pendingLoginPrompt = "Engine Settings" to
                                "Sign in with Google to configure video generation engines and backend endpoints."
                        },
                        onRequestGoogleSignIn = {
                            pendingLoginPrompt = "Lufash AI" to
                                "Sign in with Google to generate videos, enhance prompts with AI, and save creations."
                        },
                        onSignOut = onExitGuest
                    )
                }

                composable(StudioRoutes.CREATIONS) {
                    MyCreationsScreen(
                        isGuest = true,
                        creationsState = CreationsUiState.Success(emptyList()),
                        onBack = { navController.popBackStack() },
                        onCreateNew = { navController.popBackStack(StudioRoutes.WORKSPACE, inclusive = false) },
                        onOpenPreview = {},
                        onRemixCreation = {},
                        onDownloadCreation = {},
                        onDeleteCreation = {},
                        onContinueWithGoogle = {
                            pendingLoginPrompt = "My Creations" to
                                "Sign in with Google to access private saved projects and cloud sync."
                        }
                    )
                }
            }
        }
    }

    pendingLoginPrompt?.let { (featureName, reason) ->
        GuestLoginPromptDialog(
            featureName = featureName,
            reason = reason,
            onAuthSuccess = {
                pendingLoginPrompt = null
                onAuthSuccess()
            },
            onDismiss = { pendingLoginPrompt = null }
        )
    }
}

@Composable
private fun LufashStudioNav(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StudioViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = CreationsRepository(db)
                val memorySystem = MemorySystem(db = db, creationsRepository = repository)
                val orchestrator = HybridBrainOrchestrator(
                    promptIntelligence = PromptIntelligenceAgent(),
                    visionIntelligence = VisionIntelligenceAgent(),
                    memorySystem = memorySystem,
                    sceneAndCameraPlanner = SceneAndCameraPlanner(),
                    requestBuilder = GenerationRequestBuilder(),
                    modelRouter = AiModelRouter(ModularVideoEngineRouter()),
                    qualityEvaluator = QualityEvaluationAgent()
                )
                val gateway = LufashApiGateway(
                    orchestrator = orchestrator,
                    creationsRepository = repository,
                    memorySystem = memorySystem
                )
                StudioViewModel(
                    repository = repository,
                    settingsStore = SettingsStore(app),
                    promptDirectorService = PromptDirectorService(),
                    apiGateway = gateway,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val creationsState by viewModel.creationsState.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val jobState by viewModel.jobState.collectAsStateWithLifecycle()
    val engineSettings by viewModel.engineSettings.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showEngineSettings by remember { mutableStateOf(false) }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val navController = rememberNavController()

    Scaffold(
        containerColor = CineObsidian,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = StudioRoutes.WORKSPACE
            ) {
                composable(StudioRoutes.WORKSPACE) {
                    val creationsCount = (creationsState as? CreationsUiState.Success)?.items?.size ?: 0
                    WorkspaceScreen(
                        isGuest = false,
                        userEmail = userEmail,
                        userDisplayName = userDisplayName,
                        creationsCount = creationsCount,
                        draft = draft,
                        jobState = jobState,
                        onSelectMode = viewModel::selectMode,
                        onUpdatePrompt = viewModel::updatePrompt,
                        onAddOmniReferences = { uris, category ->
                            viewModel.addOmniReferences(context, uris, category)
                        },
                        onReplaceOmniReference = { id, uri ->
                            viewModel.replaceOmniReference(context, id, uri)
                        },
                        onRemoveOmniReference = viewModel::removeOmniReference,
                        onUpdateOmniCategory = viewModel::updateOmniReferenceCategory,
                        onUpdateOmniDescription = viewModel::updateOmniReferenceDescription,
                        onMoveOmniReference = viewModel::moveOmniReference,
                        onSelectImageToVideo = { uri -> viewModel.setImageToVideoUri(context, uri) },
                        onRemoveImageToVideo = { viewModel.setImageToVideoUri(context, null) },
                        onSelectFirstFrame = { uri -> viewModel.setFirstFrameUri(context, uri) },
                        onRemoveFirstFrame = { viewModel.setFirstFrameUri(context, null) },
                        onSelectLastFrame = { uri -> viewModel.setLastFrameUri(context, uri) },
                        onRemoveLastFrame = { viewModel.setLastFrameUri(context, null) },
                        onSetDuration = viewModel::setDuration,
                        onSetAspectRatio = viewModel::setAspectRatio,
                        onSetResolution = viewModel::setResolution,
                        onSetModelId = viewModel::setModelId,
                        onGenerateVideo = {
                            viewModel.generateVideo(context) { id ->
                                navController.navigate(StudioRoutes.preview(id))
                            }
                        },
                        onCancelGeneration = viewModel::cancelActiveGeneration,
                        onClearJobState = viewModel::clearJobState,
                        onDownloadCreation = { creation ->
                            viewModel.downloadCreationToGallery(context, creation)
                        },
                        onRegenerateCreation = { creation ->
                            viewModel.loadCreationIntoDraft(creation)
                        },
                        onToggleSaveCreation = viewModel::toggleSavedInLibrary,
                        onOpenMyCreations = {
                            navController.navigate(StudioRoutes.CREATIONS)
                        },
                        onOpenFullPreview = { creationId ->
                            navController.navigate(StudioRoutes.preview(creationId))
                        },
                        onOpenEngineSettings = { showEngineSettings = true },
                        onSignOut = {
                            signOut(
                                credentialManager = credentialManager,
                                scope = scope,
                                onSignOutComplete = onSignedOut
                            )
                        }
                    )
                }

                composable(StudioRoutes.CREATIONS) {
                    MyCreationsScreen(
                        isGuest = false,
                        creationsState = creationsState,
                        onBack = { navController.popBackStack() },
                        onCreateNew = {
                            navController.popBackStack(StudioRoutes.WORKSPACE, inclusive = false)
                        },
                        onOpenPreview = { creationId ->
                            navController.navigate(StudioRoutes.preview(creationId))
                        },
                        onRemixCreation = { creation ->
                            viewModel.loadCreationIntoDraft(creation)
                            navController.popBackStack(StudioRoutes.WORKSPACE, inclusive = false)
                        },
                        onDownloadCreation = { creation ->
                            viewModel.downloadCreationToGallery(context, creation)
                        },
                        onDeleteCreation = { creation ->
                            viewModel.deleteCreation(creation)
                        }
                    )
                }

                composable(
                    route = StudioRoutes.PREVIEW,
                    arguments = listOf(navArgument("creationId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val creationId = backStackEntry.arguments?.getString("creationId").orEmpty()
                    val items = (creationsState as? CreationsUiState.Success)?.items.orEmpty()
                    val creation = items.firstOrNull { it.id == creationId }
                        ?: (jobState as? GenerationJobUiState.Succeeded)
                            ?.creation
                            ?.takeIf { it.id == creationId }

                    VideoPreviewScreen(
                        creation = creation,
                        onBack = { navController.popBackStack() },
                        onGenerateAgain = { target ->
                            viewModel.loadCreationIntoDraft(target)
                            navController.popBackStack(StudioRoutes.WORKSPACE, inclusive = false)
                        },
                        onToggleSave = { target ->
                            viewModel.toggleSavedInLibrary(target)
                        },
                        onDownload = { target ->
                            viewModel.downloadCreationToGallery(context, target)
                        }
                    )
                }
            }
        }
    }

    if (showEngineSettings) {
        EngineSettingsDialog(
            settings = engineSettings,
            onSaveBackendUrl = viewModel::saveCustomBackendUrl,
            onSelectDefaultModel = { modelId ->
                viewModel.setModelId(modelId)
            },
            onSaveOrchestratorSettings = viewModel::saveOrchestratorSettings,
            onDismiss = { showEngineSettings = false }
        )
    }
}
