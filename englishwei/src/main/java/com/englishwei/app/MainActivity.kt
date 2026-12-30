package com.englishwei.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.*
import com.englishwei.app.ui.*
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm by viewModels<ExploreViewModel>()
    private val practice by viewModels<PracticeViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EnglishWeiTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        val nav = rememberNavController()
                        val snackbar = remember { SnackbarHostState() }
                        LaunchedEffect(Unit) {
                            for (target in vm.navigation) {
                                nav.navigate(target) {
                                    if (target.startsWith("scene/")) popUpTo("home")
                                    launchSingleTop = true
                                }
                            }
                        }
                        LaunchedEffect(vm.message) {
                            vm.message?.let {
                                snackbar.showSnackbar(it)
                                vm.dismiss()
                            }
                        }
                        NavHost(nav, "home") {
                            composable("home") {
                                HomeScreen(vm, settings = { nav.navigate("settings") { launchSingleTop = true } },
                                    tryInk = { nav.navigate("handwriting") { launchSingleTop = true } },
                                    camera = { nav.navigate("camera") { launchSingleTop = true } },
                                    open = { nav.navigate("scene/$it") { launchSingleTop = true } })
                            }
                            composable("settings") {
                                SettingsScreen(vm, practice, { nav.popBackStack() }) {
                                    nav.navigate("handwriting") { launchSingleTop = true }
                                }
                            }
                            composable("handwriting") { HandwritingPractice { nav.popBackStack() } }
                            composable("camera") { CameraScreen(vm) { nav.popBackStack("home", false) } }
                            composable("crop") {
                                CropScreen(vm) {
                                    vm.discard()
                                    nav.popBackStack("camera", false)
                                }
                            }
                            composable("scene/{id}") { entry ->
                                val id = requireNotNull(entry.arguments?.getString("id"))
                                SceneScreen(vm, practice, id, back = { nav.popBackStack("home", false) },
                                    retake = { nav.navigate("camera") { popUpTo("home") } },
                                    capture = { nav.navigate("record/$id") { launchSingleTop = true } },
                                    watch = { nav.navigate("film/$it") { launchSingleTop = true } })
                            }
                            composable("record/{id}") { entry ->
                                val id = requireNotNull(entry.arguments?.getString("id"))
                                VideoCaptureScreen(practice, id, back = { nav.popBackStack() }) { video ->
                                    nav.navigate("film/$video") { popUpTo("scene/$id") }
                                }
                            }
                            composable("film/{id}") { entry ->
                                FilmScreen(practice, vm.beta, requireNotNull(entry.arguments?.getString("id"))) { nav.popBackStack() }
                            }
                        }
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                        val access by vm.beta.access.collectAsState()
                        LaunchedEffect(access.binding) {
                            if (access.active && practice.sync.matches(access.binding)) practice.sync.schedule()
                        }
                        val grant by vm.beta.grants.collectAsState()
                        if (vm.showAccess && grant == null) {
                            OnlineIntro(vm, practice)
                        } else if (vm.showAccess) BetaDialog(vm.beta, { vm.showAccess = false }) {
                            // Recreate both view models and the nav back stack for the new binding.
                            startActivity(Intent(this@MainActivity, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                        }
                    }
                }
            }
        }
    }
}
