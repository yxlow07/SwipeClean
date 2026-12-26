package app.swipeclean

import app.swipeclean.core.faces.FaceVector
import app.swipeclean.core.faces.Matcher
import app.swipeclean.core.faces.Square
import app.swipeclean.core.faces.group
import app.swipeclean.core.faces.mergeGroups
import app.swipeclean.core.faces.squareAround
import app.swipeclean.core.faces.toBytes
import app.swipeclean.core.faces.toVector
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ClusteringTest {
    /** Faces on a circle: likeness is the cosine of the angle between them. */
    private fun face(id: Long, degrees: Double, owner: Long? = null, current: Long? = owner, banned: Set<Long> = emptySet()) =
        FaceVector(
            id,
            floatArrayOf(cos(Math.toRadians(degrees)).toFloat(), sin(Math.toRadians(degrees)).toFloat()),
            owner,
            current,
            banned,
        )

    private fun grouped(vararg faces: FaceVector) = group(faces.toList()).map { it.faces.toSet() }.toSet()

    @Test
    fun alikeFacesJoinAndDifferentOnesDoNot() {
        assertEquals(
            setOf(setOf(1L, 2L, 3L), setOf(4L, 5L)),
            grouped(face(1, 0.0), face(2, 20.0), face(3, 40.0), face(4, 150.0), face(5, 160.0)),
        )
    }

    @Test
    fun aChainOfSmallStepsDoesNotJoinTheEnds() {
        // Each step is alike enough on its own; the first and last are opposites.
        val groups = grouped(*Array(7) { face(it + 1L, it * 30.0) })
        assertEquals(true, groups.none { 1L in it && 7L in it })
    }

    @Test
    fun twoFacesInOnePhotoAreTwoPeople() = runTest {
        fun at(id: Long, photo: Long) = FaceVector(id, floatArrayOf(1f, 0f), photo = photo)
        assertEquals(2, group(listOf(at(1, 9), at(2, 9), at(3, 8))).size)
        assertEquals(8L, Matcher(listOf(FaceVector(1, floatArrayOf(1f, 0f), current = 7))).place(at(2, 9), setOf(7)) { 8L })
    }

    @Test
    fun theMatcherSaysHowCloseTheNearestPersonIs() {
        val matcher = Matcher(listOf(FaceVector(1, floatArrayOf(1f, 0f), current = 7)))
        assertEquals(1f, matcher.closest(floatArrayOf(1f, 0f)), 0.001f)
        assertEquals(0f, matcher.closest(floatArrayOf(0f, 1f)), 0.001f)
    }

    @Test
    fun peopleYouToldApartStayApart() {
        assertEquals(setOf(setOf(1L), setOf(2L)), grouped(face(1, 0.0, owner = 10), face(2, 5.0, owner = 11)))
    }

    @Test
    fun aRejectedFaceIsNotPutBack() {
        assertEquals(
            setOf(setOf(1L), setOf(2L)),
            grouped(face(1, 0.0, owner = 10), face(2, 5.0, banned = setOf(10))),
        )
    }

    @Test
    fun facesYouMergedStayOnePersonHoweverDifferent() {
        val result = group(listOf(face(1, 0.0, owner = 10), face(2, 180.0, owner = 10), face(3, 175.0)))
        assertEquals(listOf(10L), result.map { it.person })
        assertEquals(setOf(1L, 2L, 3L), result.single().faces.toSet())
    }

    @Test
    fun aGroupKeepsThePersonItAlreadyHad() {
        val result = group(listOf(face(1, 0.0, current = 7), face(2, 10.0, current = 7), face(3, 180.0, current = 7)))
        assertEquals(listOf(7L), result.single { 1L in it.faces }.let { listOf(it.person) })
        assertEquals(null, result.single { 3L in it.faces }.person)
    }

    @Test
    fun theScanPlacesNewFacesWithPeopleItKnows() = runTest {
        var next = 100L
        val matcher = Matcher(listOf(face(1, 0.0, current = 5), face(2, 120.0, owner = 5)))
        assertEquals(5L, matcher.place(face(3, 10.0)) { next++ })
        // Close to the second look of the same person, not to the average of both.
        assertEquals(5L, matcher.place(face(4, 110.0)) { next++ })
        assertEquals(100L, matcher.place(face(5, 240.0)) { next++ })
        assertEquals(101L, matcher.place(face(6, 0.0, banned = setOf(5))) { next++ })
    }

    @Test
    fun embeddingsSurviveStorage() {
        // 512 values of length 1, as the model gives.
        val raw = FloatArray(512) { sin(it * 1.7).toFloat() }
        val length = sqrt(raw.map { it * it }.sum())
        val vector = FloatArray(512) { raw[it] / length }
        assertArrayEquals(vector, vector.toBytes().toVector(), 0.002f)
    }

    @Test
    fun mergingPutsWholeGroupsTogetherAndSplitsNone() {
        // The second group is wide apart within itself, and still moves as one.
        val groups = listOf(
            listOf(face(1, 0.0, current = 1), face(2, 5.0, current = 1)),
            listOf(face(3, 2.0, current = 2), face(4, 50.0, current = 2)),
            listOf(face(5, 180.0, current = 3)),
        )
        assertEquals(listOf(setOf(0, 1)), mergeGroups(groups).map { it.toSet() })
    }

    @Test
    fun twoHandMadeGroupsAreNotMerged() {
        val groups = listOf(listOf(face(1, 0.0, owner = 1)), listOf(face(2, 1.0, owner = 2)))
        assertEquals(emptyList<List<Int>>(), mergeGroups(groups))
    }
}

class CropTest {
    @Test
    fun theCropIsASquareInsideThePicture() {
        // A face in the corner: the square slides in rather than shrinking.
        assertEquals(Square(0, 0, 140), squareAround(0f, 0f, 80f, 100f, 1000, 800))
        assertEquals(Square(860, 660, 140), squareAround(920f, 700f, 1000f, 800f, 1000, 800))
        // A face larger than the picture is high.
        assertEquals(Square(100, 0, 800), squareAround(100f, 0f, 900f, 800f, 1000, 800))
    }
}
