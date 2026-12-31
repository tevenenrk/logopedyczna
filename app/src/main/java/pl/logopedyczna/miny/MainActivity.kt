package pl.logopedyczna.miny

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import pl.logopedyczna.miny.calibration.Calibration
import pl.logopedyczna.miny.calibration.CalibrationDialog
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
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.concurrent.thread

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

    /** Trwająca nauka min albo null, gdy dziecko po prostu ćwiczy. */
    private var teaching: Teaching? = null

    /** Trwające zdjęcia min dorosłego albo null. */
    private var calibration: Calibration? = null
    private val store by lazy { CalibrationStore(File(filesDir, "kalibracja")) }
    private var calibrationDialog: CalibrationDialog? = null
    private val packageFile by lazy { File(cacheDir, "pakiet/miny-kalibracja.zip") }

    private lateinit var stage: StageView
    private lateinit var card: View
    private lateinit var pictogram: PictogramView
    private lateinit var title: TextView
    private lateinit var stars: StarsView
    private lateinit var message: TextView
    private lateinit var permissionPanel: View
    private lateinit var next: View
    private lateinit var settingsButton: View
    private lateinit var teachPanel: View
    private lateinit var teachTitle: TextView
    private lateinit var teachText: TextView
    private lateinit var teachHelp: TextView
    private lateinit var teachPrimary: Button
    private lateinit var teachSecondary: Button
    private lateinit var countdown: TextView
    private lateinit var thumbs: LinearLayout

    private val askForCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else permissionPanel.visibility = View.VISIBLE
    }

    private val savePackage = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) export({ contentResolver.openOutputStream(uri) ?: throw IOException("Brak dostępu do $uri") }) {
            Toast.makeText(this, R.string.calib_saved, Toast.LENGTH_LONG).show()
        }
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
        settingsButton = findViewById(R.id.settings)
        teachPanel = findViewById(R.id.teach_panel)
        teachTitle = findViewById(R.id.teach_title)
        teachText = findViewById(R.id.teach_text)
        teachHelp = findViewById(R.id.teach_help)
        teachPrimary = findViewById(R.id.teach_primary)
        teachSecondary = findViewById(R.id.teach_secondary)
        findViewById<View>(R.id.teach_close).setOnClickListener { if (calibration != null) stopCalibration() else stopTeaching() }
        countdown = findViewById(R.id.countdown)
        thumbs = findViewById(R.id.calib_thumbs)

        settings = Settings(getSharedPreferences("ustawienia", MODE_PRIVATE))
        applySettings()
        next.setOnClickListener { goTo(session.next()) }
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
        calibrationDialog?.dismiss()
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
        calibration?.let { return onCalibrationFrame(it, frame, dt) }
        teaching?.let { return onTeachingFrame(it, frame, dt) }

        val score = frame.reading?.scores?.get(session.exercise.ordinal)
        when (session.update(score, dt)) {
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
        for (v in listOf(next, stars, settingsButton)) v.visibility = if (practice) View.VISIBLE else View.GONE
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

    private fun openCalibration() {
        calibrationDialog?.dismiss()
        calibrationDialog = CalibrationDialog(
            this, store,
            onStart = ::startCalibration,
            onSend = ::sendPackage,
            onSave = { savePackage.launch(packageFile.name) },
            onRemoved = { packageFile.delete() },
        ).also { it.show() }
    }

    private fun startCalibration(person: Int) {
        stage.stopReward()
        analyzer?.recalibrateRequested = true
        calibration = Calibration(person, store.missing(person))
        message.visibility = View.INVISIBLE
        findViewById<TextView>(R.id.now).setText(R.string.now_calibration)
        showPracticeControls(false)
        showCalibration(faceVisible = false)
    }

    private fun stopCalibration() {
        calibration = null
        countdown.visibility = View.GONE
        thumbs.visibility = View.GONE
        thumbs.removeAllViews()
        card.visibility = View.VISIBLE
        findViewById<TextView>(R.id.now).setText(R.string.now)
        showPracticeControls(true)
        goTo(session.enabled.first())
    }

    private fun onCalibrationFrame(c: Calibration, frame: AnalyzedFrame, dt: Long) {
        val pose = c.pose
        val shot = c.onFrame(dt)
        if (shot != null && pose != null) {
            try {
                if (shot == 1) store.clear(c.person, pose)
                store.save(c.person, pose, shot, frame)
            } catch (e: IOException) {
                Log.e(TAG, "Nie udało się zapisać zdjęcia", e)
                Toast.makeText(this, R.string.calib_photo_error, Toast.LENGTH_LONG).show()
                return stopCalibration()
            }
            if (c.phase == Calibration.Phase.REVIEW) showThumbs(store.photos(c.person, pose))
        }
        // Bez filtrów: dorosły ma widzieć swoją prawdziwą minę.
        stage.setEffect(Exercise.TONGUE, 0f)
        stage.show(frame)
        showCalibration(faceVisible = frame.face != null)
    }

    private fun showCalibration(faceVisible: Boolean) {
        val c = calibration ?: return
        val pose = c.pose
        val phase = c.phase
        val done = pose == null
        val shooting = phase == Calibration.Phase.COUNTDOWN || phase == Calibration.Phase.SHOOTING
        val review = phase == Calibration.Phase.REVIEW

        // Karta z rysunkową miną; dla zwykłej i otwartej buzi wystarczy opis.
        card.visibility = if (pose?.exercise == null) View.GONE else View.VISIBLE
        pose?.exercise?.let { pictogram.exercise = it }
        pictogram.progress = 0f
        setText(title, pose?.title.orEmpty())

        countdown.visibility = if (shooting) View.VISIBLE else View.GONE
        setText(countdown, if (phase == Calibration.Phase.COUNTDOWN) c.secondsLeft.toString() else "★")
        thumbs.visibility = if (review) View.VISIBLE else View.GONE

        setText(teachTitle, if (done) getString(R.string.calib_person, c.person) else getString(R.string.calib_title, c.person, c.step, c.steps))
        setText(teachText, if (done) getString(R.string.calib_done) else pose.hint)
        val help = when {
            done -> R.string.calib_done_help
            review -> R.string.calib_review
            shooting -> R.string.calib_hold
            !faceVisible -> R.string.calib_no_face
            c.step == 1 -> R.string.calib_help
            else -> null
        }
        teachHelp.visibility = if (help == null) View.GONE else View.VISIBLE
        if (help != null) setText(teachHelp, getString(help))

        setText(teachPrimary, getString(if (done) R.string.calib_next_person else if (review) R.string.calib_next else R.string.calib_shoot))
        setText(teachSecondary, getString(if (done) R.string.calib_finish else if (review) R.string.calib_again else R.string.calib_skip))
        teachPrimary.isEnabled = !shooting && (done || review || faceVisible)
        teachSecondary.isEnabled = !shooting
        teachPrimary.setOnClickListener {
            when {
                done -> startCalibration(store.newPerson())
                review -> { c.next(); showCalibration(faceVisible) }
                else -> { c.start(); showCalibration(faceVisible) }
            }
        }
        teachSecondary.setOnClickListener {
            when {
                done -> { stopCalibration(); openCalibration() }
                review -> { c.start(); showCalibration(faceVisible) }
                else -> { c.next(); showCalibration(faceVisible) }
            }
        }
    }

    private fun showThumbs(photos: List<File>) {
        thumbs.removeAllViews()
        for (photo in photos) thumbs.addView(
            ImageView(this).apply {
                setImageBitmap(BitmapFactory.decodeFile(photo.path, BitmapFactory.Options().apply { inSampleSize = 2 }))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
        )
    }

    private fun sendPackage() = export({ packageFile.apply { parentFile?.mkdirs() }.outputStream() }) {
        val uri = FileProvider.getUriForFile(this, "$packageName.pakiety", packageFile)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(packageFile.name, uri)
        startActivity(Intent.createChooser(send, getString(R.string.calib_send)))
    }

    /** Pakuje zdjęcia poza głównym wątkiem, a potem na nim woła [onReady]. */
    private fun export(open: () -> OutputStream, onReady: () -> Unit) {
        thread(name = "pakiet") {
            val ok = try {
                store.export(open())
                true
            } catch (e: IOException) {
                Log.e(TAG, "Nie udało się przygotować pakietu", e)
                false
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (ok) onReady() else Toast.makeText(this, R.string.calib_export_error, Toast.LENGTH_LONG).show()
            }
        }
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
            onCalibration = ::openCalibration,
            // Android zgłasza zamknięcie z opóźnieniem, gdy może już być otwarte następne okno.
            onClose = { if (settingsDialog === opened) settingsDialog = null },
        )
        settingsDialog = opened
        opened.show()
    }

    private companion object {
        const val TAG = "SmieszneMiny"
    }
}
