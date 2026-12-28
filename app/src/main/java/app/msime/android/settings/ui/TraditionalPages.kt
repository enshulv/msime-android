package app.msime.android.settings.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import app.msime.android.R
import app.msime.android.settings.ScriptDisplay
import java.util.Collections
import java.util.WeakHashMap

internal class TypedField(val owner: Any?, val text: String)

internal class TypedFields : ViewModel() {
    var fields: List<TypedField>? = null
}

object TraditionalPages : Application.ActivityLifecycleCallbacks {
    private val windows: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

    fun register(application: Application) = application.registerActivityLifecycleCallbacks(this)

    override fun onActivityStarted(activity: Activity) {
        val root = activity.window.decorView
        val followed = root.getTag(R.id.traditional_pages)
        if (followed == null) {
            follow(root)
            putBack(activity)
        } else if (followed != TraditionalDisplay(activity).enabled && !hasOpenInputWindow(activity)) {
            setAside(activity)
            activity.recreate()
        }
    }

    private fun setAside(activity: Activity) {
        typedFields(activity)?.fields = inputs(activity.window.decorView)
            .map { TypedField(it.getTag(R.id.input_owner), it.text.toString()) }
            .toList()
    }

    private fun putBack(activity: Activity) {
        val kept = typedFields(activity) ?: return
        val typed = kept.fields ?: return
        kept.fields = null
        val fields = inputs(activity.window.decorView).toList()
        if (fields.size != typed.size) return
        fields.zip(typed).forEach { (field, was) ->
            if (field.getTag(R.id.input_owner) == was.owner) field.setText(was.text)
        }
    }

    private fun typedFields(activity: Activity): TypedFields? =
        (activity as? ViewModelStoreOwner)?.let { ViewModelProvider(it)[TypedFields::class.java] }

    private fun hasOpenInputWindow(activity: Activity): Boolean = windows.any { root ->
        root !== activity.window.decorView && root.isAttachedToWindow &&
            inputs(root).any { it.context.activity() === activity }
    }

    private fun inputs(view: View): Sequence<EditText> = sequence {
        if (view is EditText) yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(inputs(view.getChildAt(index)))
    }

    internal fun followWindowOf(view: View) {
        if (view.context.activity() == null) return
        whenAttached(view) { follow(it.rootView) }
    }

    private fun whenAttached(view: View, action: (View) -> Unit) {
        if (view.isAttachedToWindow) return action(view)
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(attached: View) {
                attached.removeOnAttachStateChangeListener(this)
                action(attached)
            }

            override fun onViewDetachedFromWindow(detached: View) = Unit
        })
    }

    private fun follow(root: View) {
        if (root.getTag(R.id.traditional_pages) != null) return
        val display = TraditionalDisplay(root.context)
        windows.add(root)
        root.setTag(R.id.traditional_pages, display.enabled)
        if (!display.enabled) return
        whenAttached(root) {
            it.viewTreeObserver.addOnPreDrawListener {
                display.convert(it)
                true
            }
        }
        ScriptDisplay.prepare { root.invalidate() }
        display.convert(root)
    }

    private fun Context.activity(): Activity? =
        generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
