package app.msime.android.settings.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import app.msime.android.R
import app.msime.android.settings.ScriptDisplay

object TraditionalPages : Application.ActivityLifecycleCallbacks {
    fun register(application: Application) = application.registerActivityLifecycleCallbacks(this)

    override fun onActivityStarted(activity: Activity) {
        val root = activity.window.decorView
        val followed = root.getTag(R.id.traditional_pages)
        if (followed == null) {
            follow(root)
        } else if (followed != TraditionalDisplay(activity).enabled) {
            activity.recreate()
        }
    }

    internal fun followWindowOf(view: View) {
        if (!view.context.belongsToAnActivity()) return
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

    private fun Context.belongsToAnActivity(): Boolean =
        generateSequence(this) { (it as? ContextWrapper)?.baseContext }.any { it is Activity }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
