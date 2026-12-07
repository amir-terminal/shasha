package app.shasha.tv.ui.screens.onboarding

import app.shasha.tv.ui.components.ProfileColors

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.client.IStremioAccountClient
import app.shasha.core.client.SourceException
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceTestResult
import app.shasha.core.model.XtreamCredentials
import app.shasha.core.security.Redactor
import app.shasha.tv.R
import app.shasha.tv.ui.screens.sources.describeTest
import app.shasha.tv.data.SourceRepository
import app.shasha.tv.data.SyncCoordinator
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.KIDS_GROUP
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.LocaleController
import app.shasha.tv.platform.SecretKeys
import app.shasha.tv.platform.SecretStore
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.TeamDirectory
import app.shasha.tv.ui.screens.teams.TeamPicker
import app.shasha.tv.ui.screens.teams.sportKindOf
import javax.inject.Inject

/**
 * Shared by every setup step (scoped to the onboarding navigation graph). Picks are kept in [draft]
 * and written in one go by [finish]; only the UI language applies immediately.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    app: Application,
    private val sources: SourceRepository,
    private val sync: SyncCoordinator,
    private val settings: SettingsRepo,
    private val secrets: SecretStore,
    private val stremioAccount: IStremioAccountClient,
    private val db: ShashaDatabase,
    sportsFeed: SportsFeed,
    teamDirectory: TeamDirectory,
) : AndroidViewModel(app) {

    private val res = app.resources
    private val _draft = MutableStateFlow(initialDraft())
    val draft: StateFlow<OnboardingDraft> = _draft.asStateFlow()

    private var stremioAuthKey: String? = null

    /** 01-06: team search and popular teams; the region picked in step 01-02 decides the league. */
    val teams = TeamPicker(viewModelScope, sportsFeed, teamDirectory) { _draft.value.region }
    private var teamsStarted = false

    fun startTeams() {
        if (teamsStarted) return
        teamsStarted = true
        teams.setSports(_draft.value.sports.mapNotNull { sportKindOf(it) }.toSet())
        teams.start(emptyList())
    }

    fun toggleSport(key: String) {
        _draft.update { d -> d.copy(sports = if (key in d.sports) d.sports - key else d.sports + key) }
        teams.setSports(_draft.value.sports.mapNotNull { sportKindOf(it) }.toSet())
    }

    private fun initialDraft(): OnboardingDraft {
        val ui = LocaleController.effective(getApplication())
        return OnboardingDraft(
            form = SourceForm(id = sources.newId()),
            profiles = listOf(DraftProfile(key = 0, name = res.getString(R.string.ob_profile_you), colorIndex = 0, owner = true)),
            languages = linkedSetOf(ui, "en").filter { it in SetupChannelLanguages }.toSet(),
        )
    }

    // 01-02 Language

    /** The UI language changed (activity recreated); keep the channel languages in step. */
    fun onLanguagePicked(tag: String) {
        val lang = tag.substringBefore('-')
        if (lang in SetupChannelLanguages) _draft.update { it.copy(languages = it.languages + lang) }
    }

    fun setRegion(region: String?) = _draft.update { it.copy(region = region) }
    fun setClock(clock: ClockFormat) = _draft.update { it.copy(clock = clock) }

    // 01-03 First source

    fun chooseSource(choice: SourceChoice) = _draft.update { it.copy(form = it.form.copy(choice = choice, test = null)) }
    fun editForm(change: (SourceForm) -> SourceForm) = _draft.update { it.copy(form = change(it.form).copy(test = null)) }

    /** Copies a picked playlist file into app storage, so the USB drive can be unplugged. */
    fun importFile(uri: Uri) {
        val id = _draft.value.form.id
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "playlist.m3u"
                    val dir = File(ctx.filesDir, "playlists").apply { mkdirs() }
                    val target = File(dir, "$id.m3u")
                    ctx.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
                    name to "file://${target.absolutePath}"
                }
            }
            result.onSuccess { (name, location) -> editForm { it.copy(fileName = name, fileLocation = location) } }
                .onFailure { setTest(TestUi.Failed(res.getString(R.string.ob_file_unreadable))) }
        }
    }

    /** The config the form describes, or null if a required field is empty (message shown). */
    private fun formConfig(): SourceConfig? {
        val f = _draft.value.form
        val name = res.getString(R.string.ob_source_default_name)
        return when (f.choice) {
            SourceChoice.XTREAM -> if (f.server.isBlank() || f.username.isBlank()) null
            else SourceConfig.Xtream(f.id, name, XtreamCredentials(f.server.trim(), f.username.trim(), f.password))
            SourceChoice.M3U -> if (f.m3uUrl.isBlank()) null
            else SourceConfig.M3u(f.id, name, f.m3uUrl.trim(), f.epgUrl.trim().ifEmpty { null })
            SourceChoice.FILE -> f.fileLocation?.let { SourceConfig.M3u(f.id, f.fileName ?: name, it) }
            SourceChoice.STREMIO -> null
        }
    }

    private fun setTest(t: TestUi?) = _draft.update { it.copy(form = it.form.copy(test = t)) }

    fun testSource(onOk: () -> Unit = {}) {
        val config = formConfig() ?: run {
            setTest(TestUi.Failed(res.getString(if (_draft.value.form.choice == SourceChoice.FILE) R.string.ob_pick_file_first else R.string.ob_fill_fields)))
            return
        }
        setTest(TestUi.Running)
        viewModelScope.launch {
            val result = sources.test(config)
            setTest(describe(result))
            if (result is SourceTestResult.Ok) onOk()
        }
    }

    private fun describe(r: SourceTestResult): TestUi = describeTest(res, r)

    /**
     * "Add & continue": Stremio-only goes straight on; other kinds are tested first and only added when
     * the test passes. A new form is prepared for the next source.
     */
    fun addSource(onDone: () -> Unit) {
        if (_draft.value.form.choice == SourceChoice.STREMIO) { onDone(); return }
        val config = formConfig()
        testSource {
            if (config != null) _draft.update { d -> d.copy(sources = d.sources.filter { it.id != config.id } + config) }
            onDone()
        }
    }

    // 01-04 Stremio

    fun showStremioEmail(show: Boolean) = _draft.update { it.copy(stremio = it.stremio.copy(showEmail = show, error = null)) }
    fun editStremio(change: (StremioUi) -> StremioUi) = _draft.update { it.copy(stremio = change(it.stremio).copy(error = null)) }

    /** Skip for now: forget a sign-in made on this step. */
    fun clearStremio() {
        stremioAuthKey = null
        _draft.update { it.copy(stremio = StremioUi()) }
    }

    fun stremioSignIn() {
        val s = _draft.value.stremio
        if (s.email.isBlank() || s.password.isEmpty()) {
            _draft.update { it.copy(stremio = it.stremio.copy(error = res.getString(R.string.ob_fill_fields))) }; return
        }
        _draft.update { it.copy(stremio = it.stremio.copy(busy = true, error = null)) }
        viewModelScope.launch {
            val outcome = runCatching {
                val session = stremioAccount.login(s.email.trim(), s.password)
                session to stremioAccount.addonCollection(session)
            }
            outcome.onSuccess { (session, addons) ->
                stremioAuthKey = session.authKey
                _draft.update { it.copy(stremio = StremioUi(connectedEmail = s.email.trim(), addons = addons)) }
            }.onFailure { e ->
                val msg = when (e) {
                    is SourceException.AuthFailed -> res.getString(R.string.ob_stremio_wrong)
                    is SourceException.Network -> res.getString(R.string.ob_test_unreachable)
                    else -> res.getString(R.string.ob_stremio_failed, Redactor.redact(e.message.orEmpty(), listOf(s.email, s.password)))
                }
                _draft.update { it.copy(stremio = it.stremio.copy(busy = false, error = msg, password = "")) }
            }
        }
    }

    // 01-05 Profiles

    fun selectProfile(index: Int) = _draft.update { it.copy(selectedProfile = index) }

    fun addProfile() = _draft.update { d ->
        if (d.profiles.size >= MAX_PROFILES) return@update d
        val key = (d.profiles.maxOfOrNull { it.key } ?: 0) + 1
        val p = DraftProfile(key, res.getString(R.string.ob_profile_new, d.profiles.size + 1), colorIndex = d.profiles.size % ProfileColors.size)
        d.copy(profiles = d.profiles + p, selectedProfile = d.profiles.size)
    }

    fun editProfile(index: Int, change: (DraftProfile) -> DraftProfile) = _draft.update { d ->
        d.copy(profiles = d.profiles.mapIndexed { i, p -> if (i == index) change(p) else p })
    }

    fun removeProfile(index: Int) = _draft.update { d ->
        if (d.profiles.getOrNull(index)?.owner != false) return@update d
        d.copy(profiles = d.profiles.filterIndexed { i, _ -> i != index }, selectedProfile = 0)
    }

    // 01-06 Sports, 01-07 Interests, 01-08 Preferences

    fun update(change: (OnboardingDraft) -> OnboardingDraft) = _draft.update(change)

    /** Finish setup: write the draft, start the first sync, never ask again. */
    private val savedAddonIds = mutableMapOf<String, String>()

    fun finish(onDone: () -> Unit) {
        val d = _draft.value
        viewModelScope.launch {
            d.sources.forEach { sources.save(it) }
            // Finish can run again after Back from Building: reuse each addon's id so nothing is added twice.
            d.stremio.addons.forEach { a ->
                val id = savedAddonIds.getOrPut(a.manifestUrl) { sources.newId() }
                sources.save(SourceConfig.StremioAddon(id, a.name ?: res.getString(R.string.ob_stremio_addon), a.manifestUrl))
            }
            stremioAuthKey?.let { secrets.put(SecretKeys.STREMIO_AUTH, it) }

            db.profiles().clear()
            var ownerId = 0L
            d.profiles.forEachIndexed { i, p ->
                val id = db.profiles().insert(
                    ProfileEntity(
                        name = p.name, colorIndex = p.colorIndex, kids = p.kids, pinEnabled = p.pin, position = i, createdAtMs = System.currentTimeMillis(),
                        owner = p.owner,
                        startScreen = (if (p.start == StartScreen.KIDS_CHANNELS) StartScreen.CHANNEL_GROUP else p.start).name,
                        channelGroup = if (p.start == StartScreen.KIDS_CHANNELS) KIDS_GROUP else null,
                    ),
                )
                if (p.owner) ownerId = id
            }
            db.teams().clear(ownerId)
            db.teams().upsertAll(teams.state.value.picked.map { FollowedTeamEntity(ownerId, it.id, it.name, it.detail) })

            settings.update {
                it.copy(
                    onboardingDone = true,
                    region = d.region, clock = d.clock,
                    contentLanguages = d.languages, genres = d.genres,
                    hideAdult = d.hideAdult, hideLoops = d.hideLoops, hideOtherLanguages = d.hideOther,
                    sports = d.sports, goalAlerts = d.goalAlerts, matchDayAutoSwitch = d.matchDay,
                    autoPlayNext = d.prefs[0], instantSwitching = d.prefs[1], matchFrameRate = d.prefs[2], casting = d.prefs[3],
                    askBeforeCast = d.prefs[4], ambientMode = d.prefs[5], nightlyDeadCheck = d.prefs[6], crashReports = d.prefs[7],
                )
            }
            sync.start()
            onDone()
        }
    }
}
