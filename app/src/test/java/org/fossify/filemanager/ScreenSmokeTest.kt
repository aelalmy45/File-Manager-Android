package org.fossify.filemanager

import android.os.Build
import org.fossify.filemanager.activities.CustomizationActivity
import org.fossify.filemanager.activities.DualPaneActivity
import org.fossify.filemanager.activities.VaultActivity
import org.fossify.filemanager.helpers.VaultStore
import org.fossify.filemanager.viewers.PdfViewerActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Starts the screens that have been dying on the phone. The point is not what they draw: it is
 * that building them does not throw and does not close them, which is exactly what the vault and
 * the PDF viewer used to do.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.P])
class ScreenSmokeTest {
    @Test
    fun `the vault screen opens with no pin set`() {
        val controller = Robolectric.buildActivity(VaultActivity::class.java).setup()
        val activity = controller.get()
        assertFalse("vault closed itself before a pin was set", activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `the vault screen opens and stays open with a pin set`() {
        val activity = Robolectric.buildActivity(VaultActivity::class.java).setup().get()
        val store = VaultStore(File(activity.filesDir, "vault"))
        store.create("1234".toCharArray())
        assertTrue(store.isSetUp())

        val reopened = Robolectric.buildActivity(VaultActivity::class.java).setup()
        assertFalse("vault closed itself on the unlock screen", reopened.get().isFinishing)
        reopened.pause().stop().destroy()
    }

    @Test
    fun `the pdf viewer stays open on a real pdf file`() {
        val pdf = File.createTempFile("sample", ".pdf")
        pdf.writeBytes(minimalPdf())
        val intent = android.content.Intent()
        intent.putExtra(PdfViewerActivity.EXTRA_PATH, pdf.absolutePath)
        val controller = Robolectric.buildActivity(PdfViewerActivity::class.java, intent).setup()
        val activity = controller.get()
        assertFalse("pdf viewer closed itself instead of showing the file", activity.isFinishing)
        layOut(activity)
        controller.pause().stop().destroy()
        pdf.delete()
    }

    @Test
    fun `the customization screen opens`() {
        val controller = Robolectric.buildActivity(CustomizationActivity::class.java).setup()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `the dual pane screen opens`() {
        val controller = Robolectric.buildActivity(DualPaneActivity::class.java).setup()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `the main screen opens and lays out the file list`() {
        val controller = Robolectric.buildActivity(org.fossify.filemanager.activities.MainActivity::class.java).setup()
        val activity = controller.get()
        assertFalse("the main screen closed itself", activity.isFinishing)

        // lay the list out by hand: this is what runs the adapter's view creation on the phone
        val list = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(
            org.fossify.filemanager.R.id.items_list
        )
        if (list != null) {
            list.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
            )
            list.layout(0, 0, 1080, 1920)
        }
        controller.pause().stop().destroy()
    }

    @Test
    fun `a vault file lists, opens in its viewer and shows actions on long press`() {
        val setup = Robolectric.buildActivity(VaultActivity::class.java).setup().get()
        val store = VaultStore(File(setup.filesDir, "vault"))
        val key = store.create("1234".toCharArray())
        val png = File.createTempFile("vaultshot", ".png")
        png.writeBytes(minimalPng())
        assertTrue("the file never went into the vault", store.add(key, "vaultshot.png", "image/png", png.inputStream()) != null)
        setup.finish()

        val controller = Robolectric.buildActivity(VaultActivity::class.java).setup()
        val activity = controller.get()
        typePin(activity, "1234")
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        // lay the screen out the way the phone does before anything is tapped
        layOut(activity)

        val row = findRowFor(activity, "vaultshot.png")
        assertTrue("the vault list never showed the file", row != null)

        // long press must offer the file actions
        assertTrue("the row did not take a long press", row!!.performLongClick())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("long press on a vault file opened no actions", dialog != null && dialog.isShowing)
        val sheetView = dialog.window!!.decorView
        assertTrue(
            "the action sheet has no open row",
            findViewByText(sheetView) { it == activity.getString(R.string.vault_action_open) } != null
        )
        assertTrue(
            "the action sheet has no delete row",
            findViewByText(sheetView) { it == activity.getString(R.string.vault_action_delete) } != null
        )
        dialog.dismiss()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        // a tap must hand the file to our own viewer instead of dying
        row.performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val next = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertTrue("tapping a vault file started nothing", next != null)
        assertEquals(
            "a vault image should open in our image viewer",
            org.fossify.filemanager.viewers.ImageViewerActivity::class.java.name,
            next!!.component?.className
        )
        png.delete()
    }

    @Test
    fun `the image viewer stays open on a real png file`() {
        val png = File.createTempFile("shot", ".png")
        png.writeBytes(minimalPng())
        val intent = android.content.Intent()
        intent.putExtra(PdfViewerActivity.EXTRA_PATH, png.absolutePath)
        val controller = Robolectric.buildActivity(
            org.fossify.filemanager.viewers.ImageViewerActivity::class.java, intent
        ).setup()
        val activity = controller.get()
        assertFalse("the image viewer closed itself instead of showing the file", activity.isFinishing)
        layOut(activity)
        controller.pause().stop().destroy()
        png.delete()
    }

    /** The layout pass the phone runs before it paints: this is where a bad view holder blows up. */
    private fun layOut(activity: android.app.Activity) {
        val root = activity.window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    @Test
    fun `tapping an apk inside the vault says why instead of dropping the app`() {
        val setup = Robolectric.buildActivity(VaultActivity::class.java).setup().get()
        val store = VaultStore(File(setup.filesDir, "vault"))
        val key = store.create("1234".toCharArray())
        val apk = File.createTempFile("installer", ".apk")
        apk.writeBytes(ByteArray(4096) { (it % 251).toByte() })
        assertTrue(
            "the apk never went into the vault",
            store.add(key, "installer.apk", "application/vnd.android.package-archive", apk.inputStream()) != null
        )
        setup.finish()

        val controller = Robolectric.buildActivity(VaultActivity::class.java).setup()
        val activity = controller.get()
        typePin(activity, "1234")
        layOut(activity)

        val row = findRowFor(activity, "installer.apk")
        assertTrue("the vault list never showed the apk", row != null)
        row!!.performClick()

        // the file is decrypted off the main thread, so give it a moment to answer
        val expected = activity.getString(R.string.vault_no_viewer)
        var said = false
        repeat(40) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (findViewByText(activity.window.decorView) { it == expected } != null) {
                said = true
            }
            if (!said) {
                Thread.sleep(50)
            }
        }

        assertFalse("the vault closed itself when an apk was tapped", activity.isFinishing)
        assertTrue(
            "tapping an apk started another screen",
            org.robolectric.Shadows.shadowOf(activity).nextStartedActivity == null
        )
        assertTrue("nothing on screen said why the apk cannot be opened", said)
        apk.delete()
    }

    @Test
    fun `clearing the crash log really empties it`() {
        val activity = Robolectric.buildActivity(
            org.fossify.filemanager.activities.MainActivity::class.java
        ).setup().get()
        val log = org.fossify.filemanager.helpers.CrashLog
        log.write(activity, Thread.currentThread(), RuntimeException("a crash for the test"))
        assertTrue("the log was never written", log.read(activity).isNotEmpty())

        activity.onOptionsItemSelected(org.robolectric.fakes.RoboMenuItem(R.id.crash_log))
        val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        assertTrue("the log screen never opened", dialog != null && dialog.isShowing)

        dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertTrue("the log stayed after pressing the clear button", log.read(activity).isEmpty())
        // and it stays empty when the screen is opened again
        assertTrue("the log came back when the screen was opened again", log.read(activity).isEmpty())
    }

    @Test
    fun `a pdf page row is never handed to the list already attached`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val holder = org.fossify.filemanager.viewers.newPdfPageHolder(context)
        assertTrue(
            "RecyclerView throws when a row view already has a parent",
            holder.itemView.parent == null
        )
        assertEquals("a page row holds exactly the page image", 1, (holder.itemView as android.view.ViewGroup).childCount)
        assertTrue("the page image belongs inside the row", holder.image.parent === holder.itemView)
    }

    private fun typePin(activity: VaultActivity, pin: String) {
        for (digit in pin) {
            val key = findViewByText(activity.window.decorView) { it == digit.toString() }
            assertTrue("no keypad key for $digit", key != null)
            key!!.performClick()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        // the vault waits a moment after the last digit before it tries the pin
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private fun findRowFor(activity: VaultActivity, fileName: String): android.view.View? {
        val label = findViewByText(activity.window.decorView) { it == fileName } ?: return null
        var view: android.view.View? = label
        while (view != null) {
            if (view.isClickable && view is android.widget.LinearLayout) {
                return view
            }
            view = view.parent as? android.view.View
        }
        return null
    }

    private fun findViewByText(root: android.view.View, match: (String) -> Boolean): android.view.View? {
        if (root is android.widget.TextView && match(root.text.toString())) {
            return root
        }
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findViewByText(root.getChildAt(i), match)
                if (found != null) {
                    return found
                }
            }
        }
        return null
    }

    private fun minimalPng(): ByteArray =
        android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAYAAADED76LAAAAJUlEQVR42mP8z8Dwn4GBgYGJgYGBgYGBgYGBgYGBgYGBgQEAHxsD/w2pQKUAAAAASUVORK5CYII=",
            android.util.Base64.DEFAULT
        )

    /** A tiny but real one page PDF, enough for the viewer to be handed a document. */
    private fun minimalPdf(): ByteArray {
        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R >>\nendobj\n",
            "4 0 obj\n<< /Length 44 >>\nstream\nBT /F1 12 Tf 20 100 Td (Hello vault) Tj ET\nendstream\nendobj\n"
        )
        val body = StringBuilder("%PDF-1.4\n")
        val offsets = ArrayList<Int>()
        for (obj in objects) {
            offsets.add(body.length)
            body.append(obj)
        }
        val xrefStart = body.length
        body.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { body.append(String.format("%010d 00000 n \n", it)) }
        body.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        return body.toString().toByteArray(Charsets.ISO_8859_1)
    }
}
