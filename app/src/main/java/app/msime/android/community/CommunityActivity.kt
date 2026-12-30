/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.os.Bundle
import android.text.InputType
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import app.msime.android.R
import app.msime.android.data.Tally
import app.msime.android.net.NetFeature
import app.msime.android.settings.pageToast
import app.msime.android.settings.ui.ConsentPrompts
import app.msime.android.settings.ui.RestylingActivity
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.skin.Look
import app.msime.android.skin.MAX_SKINS
import app.msime.android.skin.SkinChoice
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import java.io.IOException

private const val ROWS_BEFORE_THE_END = 5
private const val SKIN_TAB = 0
private const val DICTIONARY_TAB = 2

class CommunityActivity : RestylingActivity() {
    private val tabNames =
        listOf(R.string.community_tab_skins, R.string.community_tab_phrases, R.string.community_tab_dictionaries)
    private lateinit var services: CommunityServices
    private lateinit var display: TraditionalDisplay
    private lateinit var prompts: ConsentPrompts
    private lateinit var shelf: CommunityShelf<Work>
    private lateinit var controls: LinearLayout
    private lateinit var results: ListView
    private lateinit var above: CommunityStatus
    private lateinit var below: CommunityStatus
    private lateinit var chips: View
    private lateinit var search: EditText
    private lateinit var stop: MenuItem
    private var looks = 0
    private val adapter = Rows()
    private var tab = SKIN_TAB
    private var category: SkinCategory? = null
    private var held = Held(emptySet(), emptySet(), emptyMap())
    private val getting = HashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        services = CommunityServices.of(this)
        display = TraditionalDisplay(this)
        prompts = ConsentPrompts(this)
        shelf = CommunityShelf(::fetch, services.background, services.main) { showState(it) }
        setContentView(page())
        if (agreed()) {
            start()
        } else {
            askToAgree()
            if (savedInstanceState == null) prompts.ask(NetFeature.COMMUNITY, accepted = ::start)
        }
        display.apply(findViewById(android.R.id.content))
    }

    override fun onResume() {
        super.onResume()
        lookAtWhatIsHeld()
    }

    override fun onDestroy() {
        shelf.close()
        super.onDestroy()
    }

    private fun agreed() = prompts.notices.agreed(NetFeature.COMMUNITY)

    private fun page(): View {
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.fitsSystemWindows = true
        val bar = MaterialToolbar(this)
        bar.setTitleTextAppearance(this, app.msime.android.R.style.TextAppearance_Msime_Toolbar)
        bar.elevation = 0f
        bar.setTitle(R.string.community_title)
        bar.setNavigationIcon(app.msime.android.R.drawable.ic_design_arrow_back)
        bar.setNavigationOnClickListener { finish() }
        stop = bar.menu.add(0, R.id.community_stop, 0, R.string.community_stop)
        stop.setOnMenuItemClickListener {
            confirmStopping()
            true
        }
        page.addView(bar)
        page.isFocusableInTouchMode = true
        controls = LinearLayout(this)
        controls.orientation = LinearLayout.VERTICAL
        controls.addView(tabs())
        val side = Ui.dp(this, 16f)
        controls.addView(
            searchBox(),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply {
                    marginStart = side
                    marginEnd = side
                }
        )
        chips = categories()
        controls.addView(chips)
        page.addView(controls)
        above = CommunityStatus(this)
        page.addView(above)
        below = CommunityStatus(this)
        results = list()
        page.addView(results, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return page
    }

    private fun tabs(): View {
        val tabs = TabLayout(this)
        tabNames.forEach { tabs.addTab(tabs.newTab().setText(it)) }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(selected: TabLayout.Tab) {
                tab = selected.position
                chips.visibility = if (tab == SKIN_TAB) View.VISIBLE else View.GONE
                reload()
            }

            override fun onTabUnselected(selected: TabLayout.Tab) = Unit

            override fun onTabReselected(selected: TabLayout.Tab) = Unit
        })
        return tabs
    }

    private fun searchBox(): View {
        search = EditText(this)
        search.hint = getString(R.string.community_search_hint)
        search.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setOnEditorActionListener { _, id, _ ->
            val asked = id == EditorInfo.IME_ACTION_SEARCH
            if (asked) reload()
            asked
        }
        return search
    }

    private fun categories(): View {
        val group = ChipGroup(this)
        group.isSingleLine = true
        group.isSingleSelection = true
        group.isSelectionRequired = true
        (listOf(null) + SkinCategory.entries).forEach { choice ->
            val chip = Chip(this)
            chip.id = View.generateViewId()
            chip.text = getString(choice?.let(::categoryName) ?: R.string.community_category_all)
            chip.isCheckable = true
            chip.isChecked = choice == category
            chip.setOnClickListener {
                if (category != choice) {
                    category = choice
                    reload()
                }
            }
            group.addView(chip)
        }
        val scroller = HorizontalScrollView(this)
        val side = Ui.dp(this, 16f)
        scroller.setPadding(side, 0, side, 0)
        scroller.clipToPadding = false
        scroller.isHorizontalScrollBarEnabled = false
        scroller.addView(group)
        return scroller
    }

    private fun list(): ListView {
        val list = ListView(this)
        list.divider = null
        list.itemsCanFocus = true
        list.addFooterView(below, null, false)
        list.adapter = adapter
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (total > 0 && first + visible >= total - ROWS_BEFORE_THE_END) shelf.more()
            }
        })
        return list
    }

    private fun confirmStopping() {
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.community_stop)
            .setMessage(display.text(getString(R.string.community_stop_explained)))
            .setPositiveButton(R.string.community_stop_confirm) { _, _ -> stopUsing() }
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.window?.decorView?.let(display::apply)
    }

    private fun stopUsing() {
        prompts.notices.withdraw(NetFeature.COMMUNITY)
        shelf.close()
        services.background.execute { services.account.forget() }
        askToAgree()
    }

    private fun askToAgree() {
        stop.isVisible = false
        controls.visibility = View.GONE
        results.visibility = View.GONE
        adapter.works = emptyList()
        adapter.notifyDataSetChanged()
        say(getString(R.string.community_needs_consent), R.string.community_agree) {
            prompts.ask(NetFeature.COMMUNITY, accepted = ::start)
        }
    }

    private fun start() {
        stop.isVisible = true
        controls.visibility = View.VISIBLE
        results.visibility = View.VISIBLE
        reload()
    }

    private fun reload() {
        if (agreed()) shelf.search(Search(search.text.toString(), category))
    }

    private fun fetch(wanted: Search, offset: Int): Answer<Page<Work>> = when (tab) {
        SKIN_TAB -> services.api.skins(wanted, offset)
        DICTIONARY_TAB -> services.api.resources(ResourceKind.DICTIONARY, wanted, offset)
        else -> services.api.resources(ResourceKind.PHRASE, wanted, offset)
    }

    private fun showState(state: ShelfState<Work>) {
        adapter.works = state.works
        adapter.notifyDataSetChanged()
        val kind = getString(tabNames[tab])
        val words = search.text.toString().trim()
        when {
            state.phase == ShelfPhase.LOADING -> say(getString(R.string.community_loading))

            state.phase == ShelfPhase.FAILED ->
                say(getString(message(state.error ?: CommunityError.SERVER)), R.string.community_retry, shelf::retry)

            state.phase == ShelfPhase.READY && state.works.isEmpty() ->
                say(getString(R.string.community_nothing_usable), R.string.community_retry, shelf::more)

            state.phase != ShelfPhase.END || state.works.isNotEmpty() -> say("")

            words.isEmpty() -> say(getString(R.string.community_nothing_yet, kind))

            else -> say(getString(R.string.community_no_match, words, kind))
        }
    }

    private fun say(text: String, button: Int = 0, pressed: () -> Unit = {}) {
        val label = if (button == 0) "" else getString(button)
        val listed = adapter.works.isNotEmpty()
        above.say(if (listed) "" else text, if (listed) "" else label, pressed)
        below.say(if (listed) text else "", if (listed) label else "", pressed)
    }

    private fun message(error: CommunityError): Int = when (error) {
        CommunityError.NOT_ALLOWED -> R.string.community_needs_consent
        CommunityError.OFFLINE -> R.string.community_offline
        CommunityError.RATE_LIMITED -> R.string.community_rate_limited
        CommunityError.GONE -> R.string.community_gone
        CommunityError.SERVER -> R.string.community_server
        CommunityError.BAD_RESPONSE -> R.string.community_bad_response
    }

    private fun lookAtWhatIsHeld() {
        val asked = ++looks
        services.background.execute {
            val found = try {
                services.held()
            } catch (e: IOException) {
                return@execute
            }
            services.main.execute {
                if (asked != looks) return@execute
                held = found
                adapter.notifyDataSetChanged()
            }
        }
    }

    private fun offer(work: Work): Offer = if (work.id in getting) {
        Offer.GETTING
    } else {
        when (held.of(work)) {
            Holding.MISSING -> Offer.GET
            Holding.OUTDATED -> Offer.UPDATE
            Holding.HELD -> if (work is SkinWork) Offer.USE else Offer.ADDED
        }
    }

    private fun act(work: Work) {
        when {
            offer(work) == Offer.USE && work is SkinWork -> use(work)
            work is SkinWork && !services.account.exists() -> explainTheAccount(work)
            else -> get(work)
        }
    }

    private fun explainTheAccount(work: Work) {
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.community_account_title)
            .setMessage(display.text(getString(R.string.community_account_explained)))
            .setPositiveButton(R.string.community_continue) { _, _ -> get(work) }
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.window?.decorView?.let(display::apply)
    }

    private fun get(work: Work) {
        if (!getting.add(work.id)) return
        adapter.notifyDataSetChanged()
        services.background.execute {
            val outcome = when (work) {
                is SkinWork -> services.acquisition.skin(work)

                is ResourceWork -> if (work.content is ResourceContent.Words) {
                    services.acquisition.dictionary(work)
                } else {
                    services.acquisition.phrases(work)
                }
            }
            services.main.execute {
                getting.remove(work.id)
                adapter.notifyDataSetChanged()
                tell(work, outcome)
                lookAtWhatIsHeld()
            }
        }
    }

    private fun tell(work: Work, outcome: Outcome) {
        val text = when (outcome) {
            Outcome.Done -> getString(R.string.community_got_skin, work.name)
            is Outcome.Taken -> taken(work, outcome.tally)
            Outcome.NotPinyin -> getString(R.string.community_not_pinyin)
            Outcome.Full -> getString(R.string.community_skins_full, MAX_SKINS)
            Outcome.Storage -> getString(R.string.community_not_saved)
            is Outcome.Failed -> getString(message(outcome.error))
        }
        toast(text)
    }

    private fun taken(work: Work, tally: Tally): String {
        if (tally.added == 0) {
            return if (tally.refused == 0) {
                getString(R.string.community_nothing_new)
            } else {
                getString(R.string.community_none_taken, tally.refused)
            }
        }
        val words = work is ResourceWork && work.content is ResourceContent.Words
        val got = if (words) R.string.community_got_dictionary else R.string.community_got_phrases
        return listOfNotNull(
            getString(got, work.name, tally.added),
            tally.present.takeIf { it > 0 }?.let { getString(R.string.community_present, it) },
            tally.refused.takeIf { it > 0 }?.let { getString(R.string.community_refused, it) }
        ).reduce { said, next -> getString(R.string.community_joined, said, next) }
    }

    private fun use(work: SkinWork) {
        val design = try {
            services.library.design(work.id)
        } catch (e: IOException) {
            null
        }
        if (design == null) return toast(getString(R.string.community_not_saved))
        val choice = SkinChoice.of(this)
        listOf(false, true).forEach { dark -> choice.choose(dark, Look.Design(work.id, design)) }
        toast(getString(R.string.community_in_use, work.name))
    }

    private fun toast(text: String) {
        applicationContext.pageToast(text)
    }

    private inner class Rows : BaseAdapter() {
        var works: List<Work> = emptyList()

        override fun getCount() = works.size

        override fun getItem(position: Int) = works[position]

        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as CommunityRow? ?: CommunityRow(parent.context)
            val work = works[position]
            row.bind(work, offer(work)) { act(work) }
            display.apply(row)
            row.nameTheButton()
            return row
        }
    }
}
