package com.ccextractor.ultimate_alarm_clock.unlock

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.ccextractor.ultimate_alarm_clock.R
import com.ccextractor.ultimate_alarm_clock.warmup.ExerciseCounter
import com.ccextractor.ultimate_alarm_clock.warmup.PoseOverlayView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Pantalla de desbloqueo con cámara: no se puede cerrar con ningún botón hasta completar
 * el ejercicio configurado (predeterminado: 1 flexión) y al terminar detiene la alarma.
 */
class ExerciseUnlockActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "ExerciseUnlock"
        private const val MIN_LIKELIHOOD = 0.6f
        private const val MAX_BODY_TILT_DEG = 40.0
        const val EXTRA_TARGET_REPS = "target_reps"
        const val EXTRA_EXERCISE_TYPE = "exercise_type"

        @Volatile
        var isActive = false
            private set

        fun intent(context: Context, reps: Int, exercise: String): Intent {
            return Intent(context, ExerciseUnlockActivity::class.java).apply {
                putExtra(EXTRA_TARGET_REPS, reps)
                putExtra(EXTRA_EXERCISE_TYPE, exercise)
            }
        }
    }

    private lateinit var previewView: PreviewView
    private lateinit var overlay: PoseOverlayView
    private lateinit var tvStatus: TextView
    private lateinit var tvHint: TextView
    private lateinit var tvCount: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val counter = ExerciseCounter()
    private var detector: PoseDetector? = null
    private var provider: ProcessCameraProvider? = null
    private var useFront = true

    private var currentExercise = ExerciseCounter.ExerciseType.PUSHUP
    private var targetReps = 1
    private var exerciseName = "PUSHUP"
    private var unlocked = false

    // Salida de emergencia: mantener 15 segundos
    private val skip = Runnable { unlockApp() }
    private val fill = object : Runnable {
        override fun run() {
            findViewById<android.widget.ProgressBar>(R.id.pbUnlockEmergency).incrementProgressBy(1)
            handler.postDelayed(this, 100L)
        }
    }
    private fun showFill(on: Boolean) {
        val bar = findViewById<android.widget.ProgressBar>(R.id.pbUnlockEmergency)
        handler.removeCallbacks(fill)
        bar.progress = 0
        bar.visibility = if (on) View.VISIBLE else View.INVISIBLE
        if (on) handler.postDelayed(fill, 100L)
    }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                Toast.makeText(this, "Camera permission required to unlock", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exercise_unlock)

        // Bloquear botón Atrás
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // No hacer nada: no se puede cerrar hasta completar el ejercicio.
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, null)
        }

        previewView = findViewById(R.id.unlockPreview)
        overlay = findViewById(R.id.unlockOverlay)
        tvStatus = findViewById(R.id.tvUnlockStatus)
        tvHint = findViewById(R.id.tvUnlockHint)
        tvCount = findViewById(R.id.tvUnlockCount)

        targetReps = intent.getIntExtra(EXTRA_TARGET_REPS, 1)
        exerciseName = intent.getStringExtra(EXTRA_EXERCISE_TYPE) ?: "PUSHUP"
        currentExercise = when (exerciseName) {
            "SQUAT" -> ExerciseCounter.ExerciseType.SQUAT
            "SITUP" -> ExerciseCounter.ExerciseType.SITUP
            "LUNGE" -> ExerciseCounter.ExerciseType.LUNGE
            "JACK" -> ExerciseCounter.ExerciseType.JACK
            else -> ExerciseCounter.ExerciseType.PUSHUP
        }

        tvStatus.text = "Do $targetReps ${exerciseLabel(exerciseName, targetReps)} to stop alarm"
        tvHint.text = getHintForExercise(currentExercise)
        tvCount.text = "0 / $targetReps"

        // Salida de emergencia
        findViewById<View>(R.id.btnUnlockEmergency).setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    handler.postDelayed(skip, 15_000L)
                    showFill(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(skip)
                    showFill(false)
                }
            }
            true
        }

        val options = com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions.Builder()
            .setDetectorMode(com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions.STREAM_MODE)
            .build()
        detector = PoseDetection.getClient(options)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, null)
        }
    }

    override fun onResume() {
        super.onResume()
        isActive = true
    }

    override fun onPause() {
        isActive = false
        super.onPause()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                provider = future.get()
                bindCamera()
            }.onFailure {
                Log.e(TAG, "Failed to start camera", it)
                tvHint.text = "Camera error"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val p = provider ?: return
        val selector = when {
            useFront && p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
            else -> CameraSelector.DEFAULT_FRONT_CAMERA
        }
        val mirrored = selector == CameraSelector.DEFAULT_FRONT_CAMERA

        val preview = Preview.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_4_3)
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

        val analysis = ImageAnalysis.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_4_3)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(executor) { proxy ->
            val media = proxy.image
            val det = detector
            if (media == null || det == null) {
                proxy.close()
                return@setAnalyzer
            }
            val rotation = proxy.imageInfo.rotationDegrees
            val w = if (rotation % 180 == 0) proxy.width else proxy.height
            val h = if (rotation % 180 == 0) proxy.height else proxy.width
            val input = InputImage.fromMediaImage(media, rotation)
            det.process(input)
                .addOnSuccessListener { pose -> handlePose(pose, w, h, mirrored) }
                .addOnFailureListener { e -> Log.w(TAG, "Detection failed", e) }
                .addOnCompleteListener { proxy.close() }
        }

        runCatching {
            p.unbindAll()
            p.bindToLifecycle(this, selector, preview, analysis)
        }.onFailure {
            Log.e(TAG, "Failed to bind camera", it)
            tvHint.text = "Camera error"
        }
    }

    private class Side(
        val shoulder: PoseLandmark,
        val elbow: PoseLandmark,
        val wrist: PoseLandmark,
        val ref: PoseLandmark?
    ) {
        val score: Float
            get() = shoulder.inFrameLikelihood + elbow.inFrameLikelihood + wrist.inFrameLikelihood
    }

    private fun buildSide(pose: Pose, sh: Int, el: Int, wr: Int, hip: Int, knee: Int, ankle: Int): Side? {
        val s = pose.getPoseLandmark(sh) ?: return null
        val e = pose.getPoseLandmark(el) ?: return null
        val w = pose.getPoseLandmark(wr) ?: return null
        if (minOf(s.inFrameLikelihood, e.inFrameLikelihood, w.inFrameLikelihood) < MIN_LIKELIHOOD) return null
        if (kotlin.math.hypot(s.position.x - e.position.x, s.position.y - e.position.y) < 40f) return null
        val ref = listOf(hip, ankle, knee)
            .mapNotNull { pose.getPoseLandmark(it) }
            .firstOrNull { it.inFrameLikelihood >= MIN_LIKELIHOOD }
        return Side(s, e, w, ref)
    }

    private fun pickSide(pose: Pose): Side? {
        val left = buildSide(
            pose,
            PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST,
            PoseLandmark.LEFT_HIP, PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_ANKLE
        )
        val right = buildSide(
            pose,
            PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST,
            PoseLandmark.RIGHT_HIP, PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_ANKLE
        )
        return when {
            left == null -> right
            right == null -> left
            else -> if (left.score >= right.score) left else right
        }
    }

    private fun angle3Points(a: PoseLandmark, b: PoseLandmark, c: PoseLandmark): Float {
        val p = a.position3D
        val q = b.position3D
        val r = c.position3D
        val ax = p.x - q.x; val ay = p.y - q.y; val az = p.z - q.z
        val bx = r.x - q.x; val by = r.y - q.y; val bz = r.z - q.z
        val mag = kotlin.math.sqrt(ax * ax + ay * ay + az * az) * kotlin.math.sqrt(bx * bx + by * by + bz * bz)
        if (mag < 1e-3f) return 180f
        val cos = ((ax * bx + ay * by + az * bz) / mag).coerceIn(-1f, 1f)
        return Math.toDegrees(kotlin.math.acos(cos).toDouble()).toFloat()
    }

    private fun elbowAngle(side: Side): Float {
        return angle3Points(side.shoulder, side.elbow, side.wrist)
    }

    private fun isBodyHorizontal(side: Side): Boolean {
        val ref = side.ref ?: return false
        val dx = abs(ref.position.x - side.shoulder.position.x)
        val dy = abs(ref.position.y - side.shoulder.position.y)
        if (dx + dy < 1f) return false
        val tilt = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        return tilt < MAX_BODY_TILT_DEG
    }

    private fun isPushupPosture(pose: Pose, side: Side): Boolean {
        if (isBodyHorizontal(side)) return true
        val ls = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER) ?: return false
        val rs = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER) ?: return false
        if (minOf(ls.inFrameLikelihood, rs.inFrameLikelihood) < MIN_LIKELIHOOD) return false
        val shoulderWidth = abs(ls.position.x - rs.position.x)
        if (shoulderWidth < 10f) return false

        val wristsOk = side.wrist.position.y >= side.shoulder.position.y - shoulderWidth * 0.35f
        if (!wristsOk) return false

        val hipType = if (side.shoulder.landmarkType == PoseLandmark.LEFT_SHOULDER) {
            PoseLandmark.LEFT_HIP
        } else {
            PoseLandmark.RIGHT_HIP
        }
        val hip = pose.getPoseLandmark(hipType)
        return if (hip != null && hip.inFrameLikelihood >= MIN_LIKELIHOOD) {
            abs(hip.position.y - side.shoulder.position.y) <= shoulderWidth * 1.65f
        } else {
            true
        }
    }

    private fun computeKneeAngle(pose: Pose, side: Side): Float {
        val isLeft = side.shoulder.landmarkType == PoseLandmark.LEFT_SHOULDER
        val pairs = if (isLeft) {
            listOf(
                Triple(PoseLandmark.LEFT_HIP, PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_ANKLE),
                Triple(PoseLandmark.RIGHT_HIP, PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_ANKLE)
            )
        } else {
            listOf(
                Triple(PoseLandmark.RIGHT_HIP, PoseLandmark.RIGHT_KNEE, PoseLandmark.RIGHT_ANKLE),
                Triple(PoseLandmark.LEFT_HIP, PoseLandmark.LEFT_KNEE, PoseLandmark.LEFT_ANKLE)
            )
        }

        for ((hId, kId, aId) in pairs) {
            val hip = pose.getPoseLandmark(hId) ?: continue
            val knee = pose.getPoseLandmark(kId) ?: continue
            val ankle = pose.getPoseLandmark(aId) ?: continue
            if (minOf(hip.inFrameLikelihood, knee.inFrameLikelihood, ankle.inFrameLikelihood) < MIN_LIKELIHOOD) {
                continue
            }
            val realAngle = angle3Points(hip, knee, ankle)
            val shinLen = abs(ankle.position.y - knee.position.y)
            return if (shinLen > 10f && realAngle > 180f) {
                val ratio = ((knee.position.y - hip.position.y) / shinLen).coerceIn(0f, 1.3f)
                val frontAngle = 80f + (ratio / 1.1f) * 95f
                minOf(realAngle, frontAngle)
            } else {
                realAngle
            }
        }
        return 180f
    }

    private fun computeTorsoAngle(pose: Pose, side: Side): Float {
        val isLeft = side.shoulder.landmarkType == PoseLandmark.LEFT_SHOULDER
        val hip = pose.getPoseLandmark(if (isLeft) PoseLandmark.LEFT_HIP else PoseLandmark.RIGHT_HIP)
        val knee = pose.getPoseLandmark(if (isLeft) PoseLandmark.LEFT_KNEE else PoseLandmark.RIGHT_KNEE)
        if (hip != null && knee != null &&
            minOf(hip.inFrameLikelihood, knee.inFrameLikelihood) >= MIN_LIKELIHOOD
        ) {
            return angle3Points(side.shoulder, hip, knee)
        }
        return if (isBodyHorizontal(side)) 0f else 90f
    }

    private fun calculateSpread(pose: Pose): Float {
        val leftAnkle = pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE) ?: return 0f
        val rightAnkle = pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE) ?: return 0f
        val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER) ?: return 0f
        val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER) ?: return 0f
        val shoulderWidth = abs(leftShoulder.position.x - rightShoulder.position.x)
        if (shoulderWidth < 1f) return 0f
        return abs(leftAnkle.position.x - rightAnkle.position.x) / shoulderWidth
    }

    private fun handlePose(pose: Pose, w: Int, h: Int, mirrored: Boolean) {
        if (unlocked) return

        val side = pickSide(pose)
        if (side == null) {
            counter.lostPosition()
            overlay.visibility = View.INVISIBLE
            tvHint.text = "Good lighting, make sure shoulders, elbows and hands are visible"
            return
        }
        overlay.visibility = View.VISIBLE

        val elbowAngle = elbowAngle(side)
        val kneeAngle = computeKneeAngle(pose, side)
        val torsoAngle = computeTorsoAngle(pose, side)
        val spread = calculateSpread(pose)
        val horizontal = isPushupPosture(pose, side)

        val isValid = when (currentExercise) {
            ExerciseCounter.ExerciseType.PUSHUP -> horizontal
            ExerciseCounter.ExerciseType.SQUAT -> kneeAngle >= 100f || kneeAngle < 100f
            ExerciseCounter.ExerciseType.SITUP -> torsoAngle >= 90f || torsoAngle < 150f
            ExerciseCounter.ExerciseType.LUNGE -> spread > 0.2f
            ExerciseCounter.ExerciseType.JACK -> true
            ExerciseCounter.ExerciseType.PLANK -> true
        }

        val counted = counter.update(
            currentExercise,
            elbowAngle,
            kneeAngle,
            torsoAngle,
            spread,
            horizontal,
            System.currentTimeMillis()
        )

        if (counted) {
            tvCount.text = "${counter.count} / $targetReps"
            if (counter.count >= targetReps) {
                unlockApp()
            }
        }

        val jointType = when (currentExercise) {
            ExerciseCounter.ExerciseType.PUSHUP -> PoseOverlayView.JointType.ELBOW
            ExerciseCounter.ExerciseType.SQUAT,
            ExerciseCounter.ExerciseType.LUNGE,
            ExerciseCounter.ExerciseType.JACK -> PoseOverlayView.JointType.KNEE
            ExerciseCounter.ExerciseType.SITUP,
            ExerciseCounter.ExerciseType.PLANK -> PoseOverlayView.JointType.HIP
        }

        val displayAngle = when (jointType) {
            PoseOverlayView.JointType.ELBOW -> counter.currentElbow
            PoseOverlayView.JointType.KNEE -> counter.currentKnee
            PoseOverlayView.JointType.HIP -> counter.currentTorso
        }

        val gauge = when (currentExercise) {
            ExerciseCounter.ExerciseType.PUSHUP -> {
                val up = ExerciseCounter.UP_ANGLE
                val down = ExerciseCounter.DOWN_ANGLE
                ((up - displayAngle) / (up - down)).coerceIn(0f, 1f)
            }
            ExerciseCounter.ExerciseType.SQUAT -> {
                val up = 160f
                val down = 100f
                ((up - displayAngle) / (up - down)).coerceIn(0f, 1f)
            }
            ExerciseCounter.ExerciseType.SITUP -> {
                val up = 150f
                val down = 105f
                ((up - displayAngle) / (up - down)).coerceIn(0f, 1f)
            }
            ExerciseCounter.ExerciseType.LUNGE -> {
                val up = 165f
                val down = 100f
                ((up - displayAngle) / (up - down)).coerceIn(0f, 1f)
            }
            ExerciseCounter.ExerciseType.JACK -> {
                val down = 1.7f
                val up = 1.1f
                ((down - currentSpread) / (down - up)).coerceIn(0f, 1f)
            }
            ExerciseCounter.ExerciseType.PLANK -> 0f
        }

        overlay.setPose(
            pose, w, h, mirrored,
            isValid, displayAngle, jointType, gauge,
            PoseOverlayView.ExerciseType.valueOf(currentExercise.name)
        )
    }

    private fun unlockApp() {
        if (unlocked) return
        unlocked = true

        // Enviar resultado a Flutter para detener la alarma
        val resultIntent = Intent("com.ccextractor.ultimate_alarm_clock.EXERCISE_UNLOCKED")
        sendBroadcast(resultIntent)

        finish()
    }

    private fun exerciseLabel(name: String, reps: Int): String {
        val one = reps == 1
        return when (name) {
            "SQUAT" -> if (one) "squat" else "squats"
            "SITUP" -> if (one) "sit-up" else "sit-ups"
            "LUNGE" -> if (one) "lunge" else "lunges"
            "JACK" -> if (one) "jumping jack" else "jumping jacks"
            else -> if (one) "push-up" else "push-ups"
        }
    }

    private fun getHintForExercise(exercise: ExerciseCounter.ExerciseType): String {
        return when (exercise) {
            ExerciseCounter.ExerciseType.PUSHUP -> "Face or side view to camera"
            ExerciseCounter.ExerciseType.SQUAT -> "Face or side view, feet shoulder-width apart"
            ExerciseCounter.ExerciseType.SITUP -> "Side view, lying down, knees bent"
            ExerciseCounter.ExerciseType.LUNGE -> "Face or side view, long step"
            ExerciseCounter.ExerciseType.JACK -> "Face view, full body"
            ExerciseCounter.ExerciseType.PLANK -> "Face or side view"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        detector?.close()
        executor.shutdown()
    }
}
