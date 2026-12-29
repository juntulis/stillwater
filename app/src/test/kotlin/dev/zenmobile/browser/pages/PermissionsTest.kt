package dev.zenmobile.browser.pages

import android.Manifest
import dev.zenmobile.browser.pages.PermissionQuestion.Answer
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.settings.FakePreferences
import dev.zenmobile.browser.ui.cameraNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PermissionDelegate

class PermissionsTest {
    private val granted = mutableSetOf<String>()
    private var now = 0L
    private val phone = PhonePermissions({ now }, granted::contains)
    private val told = mutableListOf<Boolean?>()

    @Test
    fun `what Android already allows isn't asked for`() {
        granted += Manifest.permission.CAMERA
        phone.need(listOf(Manifest.permission.CAMERA), "a", told::add)
        assertNull(phone.next)
        assertEquals(listOf<Boolean?>(true), told)
    }

    @Test
    fun `one answer is for all who need the same, by what is really allowed`() {
        val sound = listOf(Manifest.permission.RECORD_AUDIO)
        phone.need(sound + Manifest.permission.CAMERA, "a", told::add)
        phone.need(sound, "b", told::add)
        phone.need(PhonePermissions.LOCATION, "b", told::add)
        phone.need(sound + Manifest.permission.CAMERA, "c", told::add)
        granted += sound
        val first = phone.next!!
        phone.answered(first)
        assertEquals(listOf<Boolean?>(false, true, false), told)
        // A late second answer changes nothing.
        phone.answered(first)
        assertEquals(PhonePermissions.LOCATION, phone.next?.permissions)
        assertEquals(3, told.size)
    }

    @Test
    fun `what was refused isn't asked for again for an hour`() {
        val camera = listOf(Manifest.permission.CAMERA)
        assertTrue(phone.mayHave(camera))
        phone.need(camera, "a", told::add)
        phone.answered(phone.next!!)
        now += 3_599_999
        assertFalse(phone.mayHave(camera))
        phone.need(camera + Manifest.permission.RECORD_AUDIO, "b", told::add)
        assertEquals(listOf<Boolean?>(false, false), told)
        // Nobody has said anything about the microphone alone.
        phone.need(listOf(Manifest.permission.RECORD_AUDIO), "b", told::add)
        phone.answered(phone.next!!)
        now += 1
        assertTrue(phone.mayHave(camera))
        phone.need(camera, "a", told::add)
        phone.answered(phone.next!!)
        phone.forgetRefusals()
        phone.need(camera, "a", told::add)
        assertEquals(camera, phone.next?.permissions)
        // Allowed in the settings of the phone.
        phone.answered(phone.next!!)
        granted += camera
        assertTrue(phone.mayHave(camera))
    }

    @Test
    fun `nobody is asked for a page that is gone`() {
        val camera = listOf(Manifest.permission.CAMERA)
        phone.need(camera, "a", told::add)
        phone.next!!.isAsked = true
        phone.need(PhonePermissions.LOCATION, "b", told::add)
        phone.need(camera, "a", told::add)
        phone.forget("a")
        // The first one is already on the screen.
        assertEquals(listOf<Boolean?>(null), told)
        phone.answered(phone.next!!)
        assertEquals("b", phone.next?.tabId)
        phone.forget("b")
        assertNull(phone.next)
    }

    @Test
    fun `the rough location is enough`() {
        granted += Manifest.permission.ACCESS_COARSE_LOCATION
        phone.need(PhonePermissions.LOCATION, "a", told::add)
        assertEquals(listOf<Boolean?>(true), told)
        phone.need(PhonePermissions.LOCATION + Manifest.permission.CAMERA, "a", told::add)
        assertEquals(1, told.size)
    }

    @Test
    fun `sites can't ask for what the user has turned off`() {
        val settings = EngineSettings(FakePreferences())
        val all = PhonePermissions.LOCATION + Manifest.permission.CAMERA + Manifest.permission.RECORD_AUDIO
        assertTrue(all.all(settings::mayAskFor))
        settings.askLocation = false
        settings.askCamera = false
        settings.askMicrophone = false
        // Android is asked for the location only on behalf of a site that already has it.
        assertEquals(PhonePermissions.LOCATION, all.filter(settings::mayAskFor))
        assertTrue(settings.mayAskFor(Manifest.permission.ACCESS_LOCAL_NETWORK))
    }

    @Test
    fun `only what there is a question for can be allowed`() {
        assertEquals(Want.LOCATION, Want.of(PermissionDelegate.PERMISSION_GEOLOCATION))
        assertEquals(Want.COOKIES, Want.of(PermissionDelegate.PERMISSION_STORAGE_ACCESS))
        listOf(PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION, PermissionDelegate.PERMISSION_XR, PermissionDelegate.PERMISSION_TRACKING, -1).forEach { assertNull(Want.of(it)) }
        assertNull(Want.of(camera = false, microphone = false))
        assertEquals(Want.CAMERA_AND_MICROPHONE, Want.of(camera = true, microphone = true))
        assertFalse(Want.of(camera = true, microphone = false)!!.isRemembered)
    }

    @Test
    fun `nothing is read while something else is being written`() {
        val turns = Turns()
        val order = mutableListOf<String>()
        val done = mutableListOf<() -> Unit>()
        listOf("a", "b", "c").forEach { name ->
            turns.next {
                order += name
                done += it
            }
        }
        assertEquals(listOf("a"), order)
        done[0]()
        assertEquals(listOf("a", "b"), order)
        done[1]()
        done[2]()
        turns.next {
            order += "d"
            it()
        }
        turns.next { order += "e" }
        assertEquals(listOf("a", "b", "c", "d", "e"), order)
    }

    @Test
    fun `a question is answered once`() {
        val questions = Questions()
        val answers = mutableListOf<Pair<Answer, Int>>()

        fun ask() = PermissionQuestion("a", "a.example", Want.CAMERA, null, false, listOf("1", "2"), questions) { answer, camera -> answers += answer to camera }.also(questions::add)
        ask().run {
            allow(1)
            refuse()
        }
        ask().refuse()
        ask().dismiss()
        ask()
        // The page is gone.
        questions.dismissAll("a")
        assertEquals(listOf(Answer.YES to 1, Answer.NO to 0, Answer.LATER to 0, Answer.GONE to 0), answers)
        assertNull(questions.first("a"))
    }

    @Test
    fun `cameras are told apart`() {
        fun names(vararg cameras: String) = cameraNames(cameras.toList(), "front", "back", "other")
        assertEquals(listOf("back", "front"), names("Camera 0, Facing back, Orientation 90", "Camera 1, Facing front, Orientation 270"))
        assertEquals(listOf("back 1", "front", "back 2", "other"), names("Facing Back:0", "Facing front:1", "Facing back:2", "USB"))
    }
}
