package app.msime.android.online

import android.content.Context
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import app.msime.android.R
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.Decoded
import app.msime.android.net.FailureKind
import app.msime.android.net.NetClient
import app.msime.android.net.NetResult
import app.msime.android.net.decode
import app.msime.android.net.reason
import app.msime.android.services.ConnectionOutcome
import app.msime.android.services.ConnectionTester
import app.msime.android.services.ai.AiActions
import app.msime.android.services.ai.AiOptions
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.ai.BUILT_IN_PROVIDERS
import app.msime.android.services.describe
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private const val LONGEST_PROVIDER_NAME = 80

fun interface Confirmation {
    fun ask(provider: String, accept: () -> Unit, decline: () -> Unit)
}

class AiAccountPage(
    private val context: Context,
    private val providers: AiProviders,
    private val client: NetClient,
    private val tester: ConnectionTester,
    private val saved: () -> Unit = {},
    private val confirm: Confirmation
) {
    private val settings = SettingsStore(context)

    private val chooser = Spinner(context).apply { tag = "provider" }
    private val endpoint = field("endpoint", R.string.ai_endpoint, InputType.TYPE_TEXT_VARIATION_URI)
    private val model = field("model", R.string.ai_model, 0)
    private val modelChoices = Spinner(context).apply { tag = "model_choices" }
    private val token = field("token", R.string.ai_token, InputType.TYPE_TEXT_VARIATION_PASSWORD)
    private val newName = field("new_name", R.string.ai_new_name, 0)
    private val rename = button("rename", R.string.ai_rename) { askNewName() }
    private val remove = button("remove", R.string.ai_remove, Weight.DESTRUCTIVE) { removeCurrent() }
    private val message = TextView(context).apply { tag = "message" }
    private var shown = ""

    val view: View

    init {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        listOf(
            chooser, endpoint, model, modelChoices, token,
            button("save", R.string.ai_save, Weight.PRIMARY) { save() },
            button("clear_token", R.string.ai_clear_token, Weight.DESTRUCTIVE) { clearToken() },
            button("test", R.string.ai_test) { test() },
            button("models", R.string.ai_models) { queryModels() },
            message, newName,
            button("add", R.string.ai_add) { add() },
            rename, remove
        ).forEach { column.addView(it, LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
        view = column
        modelChoices.visibility = View.GONE
        modelChoices.onItemSelectedListener = onPick { model.setText(modelChoices.getItemAtPosition(it) as String) }
        list()
        chooser.onItemSelectedListener = onPick { pick(chooser.getItemAtPosition(it) as String) }
    }

    private fun ids() = BUILT_IN_PROVIDERS.map { it.id } + providers.custom().map { it.id }

    private fun list() {
        label()
        show(providers.selected())
    }

    private fun label() {
        chooser.adapter = adapter(ids()) { id -> providers.custom().find { it.id == id }?.name ?: id }
        chooser.setSelection(ids().indexOf(providers.selected()))
    }

    fun refresh() {
        stale()
    }

    private fun stale(): Boolean {
        if (providers.selected() == shown) return false
        list()
        return true
    }

    private fun show(id: String) {
        shown = id
        listOf(endpoint, model, token).forEach { it.setTag(R.id.input_owner, id) }
        endpoint.setText(providers.endpoint(id))
        model.setText(providers.model(id))
        token.setText("")
        token.hint = when (val status = providers.tokenStatus(id)) {
            CredentialStatus.Empty -> context.getString(R.string.ai_token)
            CredentialStatus.Unreadable -> context.getString(R.string.ai_token_unreadable)
            is CredentialStatus.Filled -> context.getString(R.string.ai_token_filled, status.lastFour)
        }
        val own = if (providers.custom().any { it.id == id }) View.VISIBLE else View.GONE
        rename.visibility = own
        remove.visibility = own
        modelChoices.visibility = View.GONE
    }

    private fun pick(id: String) {
        if (id == providers.selected()) return
        confirm.ask(
            id,
            {
                providers.select(id)
                show(id)
                say("")
            },
            { chooser.setSelection(ids().indexOf(providers.selected())) }
        )
    }

    private fun save(): Boolean {
        if (stale()) return false
        val id = providers.selected()
        if (!providers.setEndpoint(id, endpoint.text.toString())) {
            say(context.getString(R.string.ai_bad_endpoint))
            return false
        }
        providers.setModel(id, model.text.toString())
        val typed = token.text.toString()
        val stored = typed.isBlank() || providers.setToken(id, typed)
        show(id)
        say(context.getString(if (stored) R.string.ai_saved else R.string.ai_keystore_unavailable))
        saved()
        return stored
    }

    private fun clearToken() {
        if (stale()) return
        providers.setToken(providers.selected(), "")
        show(providers.selected())
    }

    private fun add() {
        if (newName.text.isBlank()) return
        val name = providerName(newName.text.toString()) ?: return refuseName()
        providers.select(providers.addCustom(name))
        newName.setText("")
        list()
    }

    private fun providerName(typed: String): String? = typed.filterNot { it.isISOControl() }.trim()
        .takeIf { it.isNotEmpty() && it.codePointCount(0, it.length) <= LONGEST_PROVIDER_NAME }

    private fun refuseName() = say(context.getString(R.string.ai_bad_name, LONGEST_PROVIDER_NAME))

    private fun askNewName() {
        if (stale()) return
        val current = providers.custom().find { it.id == providers.selected() } ?: return
        val field = field("renamed", R.string.ai_new_name, 0).apply { setText(current.name) }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.ai_rename)
            .setView(field)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ai_save) { _, _ -> renameTo(current.id, field.text.toString()) }
            .show()
    }

    private fun renameTo(id: String, typed: String) {
        val name = providerName(typed) ?: return refuseName()
        providers.renameCustom(id, name)
        label()
        say("")
    }

    private fun removeCurrent() {
        if (stale()) return
        providers.removeCustom(providers.selected())
        list()
    }

    private fun test() {
        if (!save()) return
        val target = providers.current() ?: return say(context.getString(R.string.ai_incomplete))
        say(context.getString(R.string.ai_testing))
        tester.test(
            AiActions.testRequest(target, AiOptions.from(settings)),
            { if (AiActions.testPassed(target, it)) null else FailureKind.NO_CONTENT }
        ) { outcome ->
            say(
                when (outcome) {
                    ConnectionOutcome.Passed -> context.getString(R.string.ai_test_passed)
                    is ConnectionOutcome.Failed -> outcome.describe(context)
                }
            )
        }
    }

    private fun queryModels() {
        if (!save()) return
        val target = providers.draft(providers.selected()) ?: return say(context.getString(R.string.ai_incomplete))
        say(context.getString(R.string.ai_testing))
        client.send(AiActions.modelsRequest(target)) { result ->
            if (result !is NetResult.Success) return@send say(describe(result))
            val names = result.decode(AiActions::parseModels)
            if (names !is Decoded.Value) return@send say(context.getString(R.string.ai_no_content))
            modelChoices.adapter = adapter(names.value) { it }
            modelChoices.visibility = View.VISIBLE
            say("")
        }
    }

    private fun describe(result: NetResult): String {
        val failure = result as? NetResult.Failure ?: return context.getString(R.string.ai_cancelled)
        return ConnectionOutcome
            .Failed(failure.kind, failure.status, failure.code.orEmpty(), failure.reason)
            .describe(context)
    }

    private fun say(text: String) {
        message.text = text
    }

    private fun field(name: String, hintText: Int, variation: Int) = EditText(context).apply {
        tag = name
        hint = context.getString(hintText)
        inputType = InputType.TYPE_CLASS_TEXT or variation
    }

    private enum class Weight { PRIMARY, SECONDARY, DESTRUCTIVE }

    private fun button(name: String, label: Int, weight: Weight = Weight.SECONDARY, action: () -> Unit) =
        Ui.button(context, context.getString(label), weight != Weight.PRIMARY).apply {
            tag = name
            if (weight == Weight.DESTRUCTIVE) {
                setTextColor(Ui.attrColor(context, com.google.android.material.R.attr.colorError))
            }
            setOnClickListener { action() }
        }

    private fun adapter(items: List<String>, label: (String) -> String) =
        object : ArrayAdapter<String>(context, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).apply { text = label(items[position]) }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getDropDownView(position, convertView, parent) as TextView)
                    .apply { text = label(items[position]) }
        }

    private fun onPick(action: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = action(position)

        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
    }
}
