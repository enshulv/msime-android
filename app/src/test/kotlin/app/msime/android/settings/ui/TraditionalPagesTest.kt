package app.msime.android.settings.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import app.msime.android.engine.loadTraditionalText
import app.msime.android.home.BackupActivity
import app.msime.android.home.VimAppsActivity
import app.msime.android.online.AiAccountActivity
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.pageToast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.net.JarURLConnection
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

private const val SWITCH = "appearance.settings_traditional"
private const val CONVERTED = '繁'
private val IDEOGRAPH = Regex("[一-鿿]")

private fun converted(text: String) = text.replace(IDEOGRAPH, CONVERTED.toString())

private fun untouched(text: CharSequence?): Boolean =
    text != null && IDEOGRAPH.findAll(text).any { it.value.single() != CONVERTED }

private fun descendants(view: View): Sequence<View> = sequence {
    yield(view)
    if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
}

private fun missed(root: View): List<String> = descendants(root).filterIsInstance<TextView>().flatMap {
    listOfNotNull(
        it.text.toString().takeIf { text -> it !is EditText && untouched(text) },
        it.hint?.toString()?.takeIf(::untouched)
    )
}.toList()

private fun shown(root: View): List<String> =
    descendants(root).filterIsInstance<TextView>().map { it.text.toString() }.toList()

private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

private fun frame(root: View) {
    idle()
    root.viewTreeObserver.dispatchOnPreDraw()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class TraditionalPagesTest {
    private val application get() = RuntimeEnvironment.getApplication()

    @Before
    fun switchOn() {
        ScriptDisplay.converter = ::converted
        settingsPreferences().edit().putBoolean(SWITCH, true).commit()
    }

    @After
    fun reset() {
        ScriptDisplay.converter = null
        ScriptDisplay.loader = null
    }

    private fun backup() = Robolectric.buildActivity(BackupActivity::class.java).setup().also { idle() }

    @Suppress("DEPRECATION")
    private fun pages(): List<Class<out Activity>> = application.packageManager
        .getPackageInfo(application.packageName, PackageManager.GET_ACTIVITIES)
        .activities!!
        .filter { it.targetActivity == null && it.name.startsWith("app.msime.android.") }
        .map { Class.forName(it.name).asSubclass(Activity::class.java) }

    @Test
    fun everyPageOfTheApplicationIsShownConverted() {
        val pages = pages()
        assertTrue("$pages", pages.size > 20)

        val left = pages.mapNotNull { page ->
            val activity = Robolectric.buildActivity(page).setup().get()
            frame(activity.window.decorView)
            val missed = missed(activity.window.decorView)
            "${page.simpleName}: $missed".takeIf { missed.isNotEmpty() }
        }

        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun everySettingsSubPageAndDocumentIsShownConverted() {
        val advanced = SettingPage.values().map { page ->
            val intent = Intent(application, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_PAGE, page.name)
                .putExtra(SettingsActivity.EXTRA_ADVANCED, true)
            val activity = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
            frame(activity.window.decorView)
            "${page.name}: ${missed(activity.window.decorView).map { it.take(40) }}"
                .takeIf { missed(activity.window.decorView).isNotEmpty() }
        }.filterNotNull()
        assertEquals(emptyList<String>(), advanced)

        val intents = SettingPage.values().map { SettingsActivity.EXTRA_PAGE to it.name } +
            listOf(DocumentPage.HELP, DocumentPage.FAQ, DocumentPage.LICENSES, DocumentPage.PRIVACY)
                .map { SettingsActivity.EXTRA_DOCUMENT to it }

        val left = intents.mapNotNull { (extra, value) ->
            val intent = Intent(application, SettingsActivity::class.java).putExtra(extra, value)
            val activity = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
            frame(activity.window.decorView)
            val missed = missed(activity.window.decorView)
            "$value: ${missed.map { it.take(40) }}".takeIf { missed.isNotEmpty() }
        }

        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun textPutOnAnOpenPageLaterIsConverted() {
        val activity = backup().get()
        val late = TextView(activity)

        (activity.findViewById<ViewGroup>(android.R.id.content)).addView(late)
        idle()
        late.text = "后来的状态"
        frame(activity.window.decorView)

        assertEquals(converted("后来的状态"), late.text.toString())
    }

    @Test
    fun whatIsTypedStaysAsTypedAndTheHintIsConverted() {
        val activity = backup().get()
        val field = EditText(activity)
        field.setText("输入的内容")
        field.hint = "提示语"

        activity.findViewById<ViewGroup>(android.R.id.content).addView(field)
        frame(activity.window.decorView)

        assertEquals("输入的内容", field.text.toString())
        assertEquals(converted("提示语"), field.hint.toString())
    }

    @Test
    fun aDialogOpenedOnAnyPageIsConverted() {
        val activity = backup().get()

        MaterialAlertDialogBuilder(activity)
            .setTitle("对话框标题")
            .setSingleChoiceItems(arrayOf("第一项", "第二项"), 0, null)
            .setPositiveButton("确认按钮", null)
            .show()
        idle()

        val decor = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(shown(decor).toString(), converted("对话框标题") in shown(decor))
        assertEquals(emptyList<String>(), missed(decor))
    }

    @Test
    fun aPopupMenuIsConverted() {
        val activity = backup().get()
        val menu = PopupMenu(activity, activity.findViewById(android.R.id.content))
        menu.menu.add("菜单项目")

        menu.show()
        idle()
        val list = shadowOf(application).latestPopupWindow.contentView
        val exactly = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        list.measure(exactly, exactly)
        list.layout(0, 0, 400, 400)
        idle()

        val root = list.rootView
        assertTrue(shown(root).toString(), converted("菜单项目") in shown(root))
    }

    @Test
    fun aPageReturnedToAfterTheSwitchChangedIsShownTheNewWay() {
        val controller = backup()
        val first = controller.get()
        controller.pause().stop()
        settingsPreferences().edit().putBoolean(SWITCH, false).commit()
        controller.restart().start().resume()
        idle()

        val simplified = controller.get()
        assertNotSame(first, simplified)
        assertTrue(shown(simplified.window.decorView).none { CONVERTED in it })

        controller.pause().stop()
        settingsPreferences().edit().putBoolean(SWITCH, true).commit()
        controller.restart().start().resume()
        idle()

        assertEquals(emptyList<String>(), missed(controller.get().window.decorView))
    }

    @Test
    fun withTheSwitchOffNothingIsConverted() {
        settingsPreferences().edit().putBoolean(SWITCH, false).commit()

        val activity = backup().get()

        assertTrue(shown(activity.window.decorView).none { CONVERTED in it })
    }

    @Test
    fun textAlreadyConvertedIsNotConvertedAgain() {
        ScriptDisplay.converter = { "〔$it〕" }
        val activity = backup().get()
        val display = TraditionalDisplay(activity)
        val label = TextView(activity)
        label.text = display.text("已经转换")

        activity.findViewById<ViewGroup>(android.R.id.content).addView(label)
        frame(activity.window.decorView)

        assertEquals("〔已经转换〕", label.text.toString())
    }

    @Test
    fun aToastFromAPageIsConverted() {
        backup().get().pageToast("保存好了")

        assertEquals(converted("保存好了"), ShadowToast.getTextOfLatestToast())
    }

    private fun <T : Activity> switchTraditionalWhileAway(controller: ActivityController<T>, on: Boolean) {
        controller.pause().stop()
        settingsPreferences().edit().putBoolean(SWITCH, on).commit()
        controller.restart().resume()
        idle()
    }

    private fun Activity.field(tag: String) = window.decorView.findViewWithTag<EditText>(tag)

    private fun saved(controller: ActivityController<*>): String {
        val state = Bundle()
        controller.saveInstanceState(state)
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        return String(parcel.marshall(), Charsets.ISO_8859_1).also { parcel.recycle() }
    }

    @Test
    fun whatIsHalfFilledInIsStillThereAfterTheSwitchChangedAndIsNotSaved() {
        val controller = Robolectric.buildActivity(AiAccountActivity::class.java).setup()
        idle()
        controller.get().field("endpoint").setText("https://half.example/v1")
        controller.get().field("token").setText("half-typed-secret")
        val first = controller.get()

        switchTraditionalWhileAway(controller, false)

        assertNotSame(first, controller.get())
        assertEquals("https://half.example/v1", controller.get().field("endpoint").text.toString())
        assertEquals("half-typed-secret", controller.get().field("token").text.toString())
        controller.get().field("endpoint").id = View.generateViewId()
        val state = saved(controller)
        assertTrue("https://half.example/v1" in state)
        assertFalse("half-typed-secret" in state)
    }

    @Test
    fun whatWasTypedForAnotherProviderIsNotPutBackUnderTheOneChosenMeanwhile() {
        val controller = Robolectric.buildActivity(AiAccountActivity::class.java).setup()
        idle()
        controller.get().field("endpoint").setText("https://half.example/v1")
        controller.get().field("token").setText("half-typed-secret")
        controller.get().field("new_name").setText("家里的")
        val first = controller.get()

        SettingsStore(first).setString(SettingKeys.AiAssistantProvider.STORAGE, "openai")
        switchTraditionalWhileAway(controller, false)

        assertNotSame(first, controller.get())
        assertEquals("https://api.openai.com/v1/chat/completions", controller.get().field("endpoint").text.toString())
        assertEquals("", controller.get().field("token").text.toString())
        assertEquals("家里的", controller.get().field("new_name").text.toString())
    }

    @Test
    fun aFieldOnThePageKeepsWhatWasTypedAfterTheSwitchChanged() {
        val controller = Robolectric.buildActivity(VimAppsActivity::class.java).setup()
        idle()
        fun field() = descendants(controller.get().window.decorView).filterIsInstance<EditText>().single()
        field().setText("org.example.half")

        switchTraditionalWhileAway(controller, false)

        assertEquals("org.example.half", field().text.toString())
    }

    @Test
    fun aPageWithAnOpenInputDialogIsNotRebuiltUnderIt() {
        val controller = backup()
        val first = controller.get()
        val field = EditText(first)
        MaterialAlertDialogBuilder(first).setTitle("输入框").setView(field).show()
        idle()
        field.setText("填到一半")

        switchTraditionalWhileAway(controller, false)

        assertSame(first, controller.get())
        assertTrue(ShadowDialog.getLatestDialog().isShowing)
        assertEquals("填到一半", field.text.toString())
    }

    @Test
    fun aUsersWordIsNotConvertedAgainHoweverManyTextsHaveBeenShown() {
        ScriptDisplay.converter = loadTraditionalText("src/main/assets/opencc", "TW")
        val activity = backup().get()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val word = TextView(activity)
        val other = TextView(activity)
        content.addView(word)
        content.addView(other)
        word.text = "里长"
        frame(activity.window.decorView)
        assertEquals("里長", word.text.toString())

        repeat(8300) {
            other.text = "第${it}条"
            activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        }
        frame(activity.window.decorView)

        assertEquals("里長", word.text.toString())
    }

    @Test
    fun theRenameFieldHoldsTheNameAsWritten() {
        val controller = Robolectric.buildActivity(AiAccountActivity::class.java).setup()
        idle()
        val activity = controller.get()
        activity.field("new_name").setText("我的服务")
        activity.window.decorView.findViewWithTag<View>("add").performClick()
        idle()

        activity.window.decorView.findViewWithTag<View>("rename").performClick()
        idle()

        val dialog = ShadowDialog.getLatestDialog().window!!.decorView
        assertEquals("我的服务", dialog.findViewWithTag<EditText>("renamed").text.toString())
    }

    private fun compiledClasses(): Map<String, ByteArray> {
        val anchor = "app/msime/android/settings/ui/TraditionalDisplay.class"
        val found = requireNotNull(javaClass.classLoader!!.getResource(anchor))
        val connection = found.openConnection()
        if (connection is JarURLConnection) {
            val jar = connection.jarFile
            return jar.entries().asSequence().filter { it.name.endsWith(".class") }
                .associate { it.name to jar.getInputStream(it).readBytes() }
        }
        val root = File(found.toURI().path.removeSuffix(anchor))
        return root.walk().filter { it.name.endsWith(".class") }
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes() }
    }

    @Test
    fun onlyTheSharedToastAndTheKeyboardMakeToasts() {
        val keyboard = listOf("ime/CandidateLongPress", "ime/GridKeyboard", "ime/ToastsKt")
        val shared = "settings/PageTextKt"

        val makers = compiledClasses().filterValues { bytes ->
            val text = String(bytes, Charsets.ISO_8859_1)
            "android/widget/Toast" in text && "makeText" in text
        }.keys.map { it.removePrefix("app/msime/android/").removeSuffix(".class").substringBefore('$') }
            .toSortedSet()

        assertEquals((keyboard + shared).toSortedSet(), makers)
    }
}
