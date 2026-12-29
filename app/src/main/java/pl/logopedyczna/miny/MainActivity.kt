package pl.logopedyczna.miny

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import pl.logopedyczna.miny.detect.AnalyzedFrame
import pl.logopedyczna.miny.detect.FaceAnalyzer
import pl.logopedyczna.miny.detect.MimicDetector
import pl.logopedyczna.miny.detect.smoothstep
import pl.logopedyczna.miny.ui.PictogramView
import pl.logopedyczna.miny.ui.SettingsDialog
import pl.logopedyczna.miny.ui.StageView
import pl.logopedyczna.miny.ui.StarsView
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private val detector = MimicDetector()
    private val session = ExerciseSession()
    private var analyzer: FaceAnalyzer? = null
    private var analysis: ImageAnalysis? = null
    private var settingsDialog: SettingsDialog? = null
    private var lastFrameMs = 0L

    private lateinit var stage: StageView
    private lateinit var card: View
    private lateinit var pictogram: PictogramView
    private lateinit var title: TextView
    private lateinit var stars: StarsView
    private lateinit var message: TextView
    private lateinit var permissionPanel: View

    private val askForCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else permissionPanel.visibility = View.VISIBLE
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            analysis?.targetRotation = displayRotation()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        stage = findViewById(R.id.stage)
        card = findViewById(R.id.card)
        pictogram = findViewById(R.id.pictogram)
        title = findViewById(R.id.title)
        stars = findViewById(R.id.stars)
        message = findViewById(R.id.message)
        permissionPanel = findViewById(R.id.permission_panel)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.overlay)) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(i.left, i.top, i.right, i.bottom)
            insets
        }

        settings = Settings(this)
        applySettings()
        findViewById<View>(R.id.next).setOnClickListener { goTo(session.exercise.next()) }
        findViewById<View>(R.id.settings).setOnClickListener { openSettings() }
        findViewById<View>(R.id.permission_button).setOnClickListener { requestCameraAgain() }
        showExercise()

        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, null)
        if (hasCamera()) startCamera() else askForCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onResume() {
        super.onResume()
        // Ktoś mógł włączyć kamerę w ustawieniach systemu i wrócić.
        if (permissionPanel.visibility == View.VISIBLE && hasCamera()) startCamera()
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        settingsDialog?.dismiss()
        analysis?.clearAnalyzer()
        analysisExecutor.execute { analyzer?.close() }
        analysisExecutor.shutdown()
    }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun requestCameraAgain() {
        if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            askForCamera.launch(Manifest.permission.CAMERA)
        } else {
            startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
    }

    private fun displayRotation(): Int = ContextCompat.getDisplayOrDefault(this).rotation

    private fun startCamera() {
        permissionPanel.visibility = View.GONE
        if (analysis != null) return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isDestroyed || analysis != null) return@addListener
            try {
                bindCamera(future.get())
            } catch (e: Exception) {
                Log.e(TAG, "Nie udało się włączyć kamery", e)
                message.text = getString(R.string.camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera(provider: ProcessCameraProvider) {
        val front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
        val resolution = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO))
            .setResolutionStrategy(ResolutionStrategy(Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
            .build()
        val useCase = ImageAnalysis.Builder()
            .setResolutionSelector(resolution)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(displayRotation())
            .build()
        val faces = FaceAnalyzer(applicationContext, mirror = front, detector) { frame ->
            runOnUiThread { if (!isDestroyed) onFrame(frame) }
        }
        useCase.setAnalyzer(analysisExecutor, faces)
        provider.bindToLifecycle(
            this,
            if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
            useCase,
        )
        analyzer = faces
        analysis = useCase
    }

    private fun onFrame(frame: AnalyzedFrame) {
        val dt = if (lastFrameMs == 0L) 0 else frame.timeMs - lastFrameMs
        lastFrameMs = frame.timeMs
        settingsDialog?.showScores(frame.scores)

        val score = frame.scores?.get(session.exercise.ordinal)
        when (session.update(score, dt)) {
            ExerciseSession.Event.REP -> stage.playBurst()
            ExerciseSession.Event.REWARD -> {
                stage.playBurst()
                stage.playReward(session.exercise, ExerciseSession.REWARD_MS)
            }
            ExerciseSession.Event.NEXT -> showExercise()
            null -> Unit
        }
        val effect = when {
            session.phase == ExerciseSession.Phase.REWARD -> 1f
            score == null -> 0f
            else -> smoothstep(0.25f, ExerciseSession.ACCEPT, score)
        }
        stage.setEffect(session.exercise, effect)
        stage.show(frame)
        stars.set(session.reps, session.repsGoal)
        pictogram.progress = if (session.waitingForRelease) 1f else session.holdProgress
        showMessage(frame)
    }

    private fun showMessage(frame: AnalyzedFrame) {
        val e = session.exercise
        val text = when {
            session.phase == ExerciseSession.Phase.REWARD -> ""
            frame.face == null -> getString(R.string.show_face)
            frame.scores == null -> getString(R.string.neutral_face)
            session.waitingForRelease -> e.release
            session.holdProgress > 0.05f -> getString(R.string.hold)
            else -> e.hint
        }
        if (message.text.toString() != text) message.text = text
        message.visibility = if (text.isEmpty()) View.INVISIBLE else View.VISIBLE
    }

    private fun goTo(e: Exercise) {
        session.select(e)
        stage.stopReward()
        showExercise()
    }

    private fun showExercise() {
        title.text = session.exercise.title
        pictogram.exercise = session.exercise
        pictogram.progress = 0f
        card.contentDescription = "${session.exercise.title}. ${session.exercise.hint}"
        stars.set(session.reps, session.repsGoal)
    }

    private fun applySettings() {
        session.repsGoal = settings.reps
        for (e in Exercise.entries) detector.sensitivity[e.ordinal] = settings.sensitivity(e)
    }

    private fun openSettings() {
        settingsDialog = SettingsDialog(
            this, settings,
            onChange = ::applySettings,
            onRecalibrate = { analyzer?.recalibrateRequested = true },
            onClose = { settingsDialog = null },
        ).also { it.show() }
    }

    private companion object {
        const val TAG = "SmieszneMiny"
    }
}
