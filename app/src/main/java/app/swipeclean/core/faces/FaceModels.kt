package app.swipeclean.core.faces

import android.content.Context
import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.dnn.Dnn
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val DETECTOR = "face_detector.onnx"
private const val EMBEDDER = "face_embedder.onnx"
private const val MIN_SCORE = 0.8f
/**
 * Faces narrower than this, in pixels of the picture looked at, are too coarse to tell apart.
 * In the model test grouping held down to 32 px and fell off below 24.
 */
private const val MIN_FACE = 32f
private const val SIDE = 112.0
/**
 * The detector misses faces much wider than about 400 px, which is every selfie. A second
 * look at a copy this small (long side) finds them.
 */
private const val SECOND_LOOK = 400.0
private const val SAME_BOX = 0.4f

/** Where the recogniser expects the eyes, nose tip and mouth corners in its 112 px input. */
private val TEMPLATE = arrayOf(
    Point(38.2946, 51.6963),
    Point(73.5318, 51.5014),
    Point(56.0252, 71.7366),
    Point(41.5493, 92.3655),
    Point(70.7299, 92.2041),
)

/** A face in a picture. The box is in fractions of the picture's size. */
class FoundFace(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Float,
    /** Width as a fraction of the longer side of the picture: how prominent it is. */
    val size: Float,
    /** Length 1, so the dot product of two is how alike they are. */
    val embedding: FloatArray,
)

/**
 * Finds faces (YuNet) and describes each one (MobileFaceNet), both run by OpenCV.
 * Not thread safe.
 */
class FaceModels(context: Context) {
    private val detector: FaceDetectorYN
    private val embedder: org.opencv.dnn.Net

    init {
        check(OpenCVLoader.initLocal()) { "OpenCV did not load" }
        fun asset(name: String) = MatOfByte(*context.assets.open(name).use { it.readBytes() })
        detector = FaceDetectorYN.create("onnx", asset(DETECTOR), MatOfByte(), Size(320.0, 320.0), MIN_SCORE, 0.3f, 100)
        embedder = Dnn.readNetFromONNX(asset(EMBEDDER))
    }

    /** [bitmap] must be upright and ARGB_8888. */
    fun find(bitmap: Bitmap): List<FoundFace> {
        val rgba = Mat()
        val image = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, image, Imgproc.COLOR_RGBA2BGR)
            val rows = detect(image, 1f).toMutableList()
            val scale = (SECOND_LOOK / max(bitmap.width, bitmap.height)).toFloat()
            if (scale < 1f) {
                val small = Mat()
                Imgproc.resize(image, small, Size(), scale.toDouble(), scale.toDouble(), Imgproc.INTER_AREA)
                rows += detect(small, scale).filter { large -> rows.none { overlap(it, large) > SAME_BOX } }
                small.release()
            }
            val width = bitmap.width.toFloat()
            val height = bitmap.height.toFloat()
            return rows.mapNotNull { row ->
                if (row[2] < MIN_FACE) return@mapNotNull null
                val embedding = embed(image, row) ?: return@mapNotNull null
                FoundFace(
                    left = (row[0] / width).coerceIn(0f, 1f),
                    top = (row[1] / height).coerceIn(0f, 1f),
                    right = ((row[0] + row[2]) / width).coerceIn(0f, 1f),
                    bottom = ((row[1] + row[3]) / height).coerceIn(0f, 1f),
                    score = row[14],
                    size = row[2] / max(width, height),
                    embedding = embedding,
                )
            }
        } finally {
            rgba.release()
            image.release()
        }
    }

    /** Each face as x, y, width, height, five points, score, in the full picture's pixels. */
    private fun detect(image: Mat, scale: Float): List<FloatArray> {
        val found = Mat()
        try {
            detector.setInputSize(image.size())
            detector.detect(image, found)
            return (0 until found.rows()).map { index ->
                FloatArray(15).also { row ->
                    found.get(index, 0, row)
                    for (i in 0 until 14) row[i] /= scale
                }
            }
        } finally {
            found.release()
        }
    }

    /** Share of the area covered by either box that both cover. */
    private fun overlap(a: FloatArray, b: FloatArray): Float {
        val width = (min(a[0] + a[2], b[0] + b[2]) - max(a[0], b[0])).coerceAtLeast(0f)
        val height = (min(a[1] + a[3], b[1] + b[3]) - max(a[1], b[1])).coerceAtLeast(0f)
        val both = width * height
        val either = a[2] * a[3] + b[2] * b[3] - both
        return if (either <= 0f) 0f else both / either
    }

    /** Turns and scales the face upright by its five points, then describes it. */
    private fun embed(image: Mat, row: FloatArray): FloatArray? {
        val points = MatOfPoint2f(*Array(5) { Point(row[4 + it * 2].toDouble(), row[5 + it * 2].toDouble()) })
        val wanted = MatOfPoint2f(*TEMPLATE)
        val aligned = Mat()
        val inliers = Mat()
        val turn = Geometry.estimateAffinePartial2D(points, wanted, inliers, Geometry.LMEDS)
        try {
            if (turn.empty()) return null
            Imgproc.warpAffine(image, aligned, turn, Size(SIDE, SIDE))
            val blob = Dnn.blobFromImage(aligned, 1 / 127.5, Size(SIDE, SIDE), Scalar(127.5, 127.5, 127.5), true)
            embedder.setInput(blob)
            val out = embedder.forward()
            val values = FloatArray(out.total().toInt())
            out.reshape(1, 1).convertTo(out, CvType.CV_32F)
            out.get(0, 0, values)
            blob.release()
            out.release()
            var sum = 0f
            for (v in values) sum += v * v
            val length = sqrt(sum)
            if (length == 0f) return null
            for (i in values.indices) values[i] /= length
            return values
        } finally {
            points.release()
            wanted.release()
            aligned.release()
            inliers.release()
            turn.release()
        }
    }
}
