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
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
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
import pl.logopedyczna.miny.calibration.CalibrationScreen
import pl.logopedyczna.miny.calibration.CalibrationStore
import pl.logopedyczna.miny.detect.AnalyzedFrame
import pl.logopedyczna.miny.detect.FaceAnalyzer
import pl.logopedyczna.miny.detect.MimicDetector
import pl.logopedyczna.miny.detect.smoothstep
import pl.logopedyczna.miny.ui.PictogramView
import pl.logopedyczna.miny.ui.SettingsDialog
import pl.logopedyczna.miny.ui.StageView
import pl.logopedyczna.miny.ui.StarsView
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    @VisibleForTesting
    internal val detector = MimicDetector()
    private val session = ExerciseSession()
    private var analyzer: FaceAnalyzer? = null
    private var analysis: ImageAnalysis? = null
    private var settingsDialog: SettingsDialog? = null
    private var lastFrameMs = 0L
    private var recentBest = 0f

    /** Trwająca nauka min albo null, gdy dziecko po prostu ćwiczy. */
    private var teaching: Teaching? = null

    /** Trwające zdjęcia min dorosłych albo null. */
    private var calibration: CalibrationScreen? = null

    private lateinit var stage: StageView
    private lateinit var card: View
    private lateinit var pictogram: PictogramView
    private lateinit var title: TextView
    private lateinit var stars: StarsView
    private lateinit var message: TextView
    private lateinit var permissionPanel: View
    private lateinit var next: View
    private lateinit var success: View
    private lateinit var settingsButton: View
    private lateinit var teachPanel: View
    private lateinit var teachTitle: TextView
    private lateinit var teachText: TextView
    private lateinit var teachHelp: TextView
    private lateinit var teachPrimary: Button
    private lateinit var teachSecondary: Button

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

        next = findViewById(R.id.next)
        success = findViewById(R.id.success)
        settingsButton = findViewById(R.id.settings)
        teachPanel = findViewById(R.id.teach_panel)
        teachTitle = findViewById(R.id.teach_title)
        teachText = findViewById(R.id.teach_text)
        teachHelp = findViewById(R.id.teach_help)
        teachPrimary = findViewById(R.id.teach_primary)
        teachSecondary = findViewById(R.id.teach_secondary)
        findViewById<View>(R.id.teach_close).setOnClickListener { stopTeaching() }

        settings = Settings(getSharedPreferences("ustawienia", MODE_PRIVATE))
        applySettings()
        next.setOnClickListener { goTo(session.next()) }
        success.setOnClickListener { confirmAttempt() }
        settingsButton.setOnClickListener { openSettings() }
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
        calibration?.dismiss()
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

    @VisibleForTesting
    internal fun onFrame(frame: AnalyzedFrame) {
        val dt = if (lastFrameMs == 0L) 0 else frame.timeMs - lastFrameMs
        lastFrameMs = frame.timeMs
        settingsDialog?.showScores(frame.reading?.scores)
        calibration?.let {
            stage.show(frame)
            return it.onFrame(frame, dt)
        }
        teaching?.let { return onTeachingFrame(it, frame, dt) }

        val score = frame.reading?.scores?.get(session.exercise.ordinal)
        // Najwyraźniejsza mina z ostatnich sekund; powoli przygasa.
        val strength = (frame.reading?.measures?.get(session.exercise.ordinal) ?: 0f) * settings.sensitivity(session.exercise)
        recentBest = maxOf(strength, recentBest - dt / ATTEMPT_MS)
        handle(session.update(score, dt))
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

    private fun handle(event: ExerciseSession.Event?) {
        when (event) {
            ExerciseSession.Event.REP -> stage.playBurst()
            ExerciseSession.Event.REWARD -> {
                stage.playBurst()
                stage.playReward(session.exercise, ExerciseSession.REWARD_MS)
                settings.raiseAfterReward(session.exercise)
                applySettings()
            }
            ExerciseSession.Event.NEXT -> showExercise()
            null -> Unit
        }
    }

    /** „Udało się!”: dziecko spróbowało, a apka tego nie zauważyła. */
    private fun confirmAttempt() {
        val event = session.confirm() ?: return
        settings.learnFromAttempt(session.exercise, recentBest)
        applySettings()
        handle(event)
        stars.set(session.reps, session.repsGoal)
    }

    private fun showMessage(frame: AnalyzedFrame) {
        val e = session.exercise
        val text = when {
            session.phase == ExerciseSession.Phase.REWARD -> ""
            frame.face == null -> getString(R.string.show_face)
            frame.reading == null -> getString(R.string.neutral_face)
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
        recentBest = 0f
        title.text = session.exercise.title
        pictogram.exercise = session.exercise
        pictogram.progress = 0f
        card.contentDescription = "${session.exercise.title}. ${session.exercise.hint}"
        stars.set(session.reps, session.repsGoal)
    }

    private fun applySettings() {
        session.repsGoal = settings.reps
        for (e in Exercise.entries) {
            detector.sensitivity[e.ordinal] = settings.sensitivity(e)
            detector.levels[e.ordinal] = settings.level(e)
        }
        val before = session.exercise
        session.enabled = Exercise.entries.filter { settings.isEnabled(it) }
        if (session.exercise != before) goTo(session.exercise)
    }

    private fun onPersonChanged() {
        settingsDialog?.dismiss()
        applySettings()
        goTo(session.enabled.first())
        analyzer?.recalibrateRequested = true
        openSettings()
    }

    private fun startTeaching() {
        stage.stopReward()
        analyzer?.recalibrateRequested = true
        teaching = Teaching(onLearned = settings::saveLearned)
        message.visibility = View.INVISIBLE
        showPracticeControls(false)
        showTeaching(neutralKnown = false)
    }

    private fun showPracticeControls(practice: Boolean) {
        for (v in listOf(next, success, stars, settingsButton)) v.visibility = if (practice) View.VISIBLE else View.GONE
        teachPanel.visibility = if (practice) View.GONE else View.VISIBLE
        // Przycisk „Następne” sam daje karcie dolny margines; bez niego trzeba go dodać.
        card.updatePadding(bottom = if (practice) 0 else card.paddingTop)
    }

    private fun stopTeaching() {
        teaching = null
        showPracticeControls(true)
        applySettings()
        goTo(session.enabled.first())
    }

    private fun onTeachingFrame(t: Teaching, frame: AnalyzedFrame, dt: Long) {
        val measures = frame.reading?.measures
        val before = t.exercise
        t.onFrame(measures, dt)
        if (t.exercise != before) stage.playBurst()
        if (t.phase == Teaching.Phase.DONE) return stopTeaching()
        val amount = if (t.phase == Teaching.Phase.BASICS_DONE) 0f else measures?.get(t.exercise.ordinal) ?: 0f
        stage.setEffect(t.exercise, smoothstep(0.15f, 0.7f, amount))
        stage.show(frame)
        pictogram.progress = amount.coerceIn(0f, 1f)
        showTeaching(neutralKnown = measures != null)
    }

    private fun showTeaching(neutralKnown: Boolean) {
        val t = teaching ?: return
        val name = settings.active?.name.orEmpty()
        val basicsDone = t.phase == Teaching.Phase.BASICS_DONE
        pictogram.exercise = t.exercise
        setText(title, t.exercise.title)
        setText(teachTitle, if (basicsDone) getString(R.string.teach_title_short, name) else getString(R.string.teach_title, name, t.step, t.steps))
        setText(teachText, when {
            basicsDone -> getString(R.string.teach_basics_done)
            !neutralKnown -> getString(R.string.teach_wait)
            t.phase == Teaching.Phase.RECORDING -> getString(R.string.teach_recording)
            else -> t.exercise.hint
        })
        setText(teachHelp, getString(when {
            basicsDone -> R.string.teach_basics_help
            t.tooWeak -> R.string.teach_weak
            else -> R.string.teach_help
        }))
        // Dłuższe wyjaśnienie tylko na początku, żeby panel nie zasłaniał buzi.
        teachHelp.visibility = if (basicsDone || t.tooWeak || t.step == 1) View.VISIBLE else View.GONE
        setText(teachPrimary, getString(if (basicsDone) R.string.teach_practice else R.string.teach_record))
        setText(teachSecondary, getString(when {
            basicsDone -> R.string.teach_harder
            settings.levelKind(t.exercise) == LevelKind.LEARNED -> R.string.teach_keep
            else -> R.string.teach_skip
        }))
        teachPrimary.isEnabled = basicsDone || (neutralKnown && t.phase == Teaching.Phase.SHOW)
        teachPrimary.setOnClickListener { if (basicsDone) stopTeaching() else t.record() }
        teachSecondary.setOnClickListener {
            if (basicsDone) t.continueWithHarder() else t.skip()
            if (t.phase == Teaching.Phase.DONE) stopTeaching() else showTeaching(neutralKnown)
        }
    }

    private fun startCalibration() {
        stage.stopReward()
        stage.setEffect(session.exercise, 0f) // dorosły ma widzieć swoją prawdziwą minę
        message.visibility = View.INVISIBLE
        for (v in listOf(next, success, stars, settingsButton)) v.visibility = View.GONE
        card.updatePadding(bottom = card.paddingTop)
        findViewById<TextView>(R.id.now).setText(R.string.now_calibration)
        calibration = CalibrationScreen(
            this, CalibrationStore(File(filesDir, "kalibracja")),
            onPose = { pose ->
                // Dla zwykłej i otwartej buzi nie ma rysunku, wystarcza opis.
                card.visibility = if (pose.exercise == null) View.GONE else View.VISIBLE
                pose.exercise?.let { pictogram.exercise = it }
                pictogram.progress = 0f
                title.text = pose.title
            },
            onClose = ::stopCalibration,
        )
    }

    private fun stopCalibration() {
        calibration = null
        card.visibility = View.VISIBLE
        findViewById<TextView>(R.id.now).setText(R.string.now)
        showPracticeControls(true)
        goTo(session.enabled.first())
    }

    private fun setText(view: TextView, text: String) {
        if (view.text.toString() != text) view.text = text
    }

    private fun openSettings() {
        if (teaching != null || calibration != null) return
        var opened: SettingsDialog? = null
        opened = SettingsDialog(
            this, settings,
            onChange = ::applySettings,
            onRecalibrate = { analyzer?.recalibrateRequested = true },
            onPersonChanged = ::onPersonChanged,
            onTeach = ::startTeaching,
            onCalibration = ::startCalibration,
            // Android zgłasza zamknięcie z opóźnieniem, gdy może już być otwarte następne okno.
            onClose = { if (settingsDialog === opened) settingsDialog = null },
        )
        settingsDialog = opened
        opened.show()
    }

    private companion object {
        const val TAG = "SmieszneMiny"

        /** Po tylu ms najwyraźniejsza mina przestaje się liczyć jako ostatnia próba. */
        const val ATTEMPT_MS = 3000f
    }
}
