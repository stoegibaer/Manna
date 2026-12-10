package dev.tobi.manna

import android.app.Application
import dev.tobi.manna.data.backup.Backup
import dev.tobi.manna.data.bible.AssetTextProvider
import dev.tobi.manna.data.bible.TextProvider
import dev.tobi.manna.data.plan.Plan
import dev.tobi.manna.data.plan.PlanRepository
import dev.tobi.manna.data.plan.Section
import dev.tobi.manna.data.progress.MannaDb
import dev.tobi.manna.data.progress.ProgressRepository
import dev.tobi.manna.data.settings.SettingsRepository
import dev.tobi.manna.reminder.Dnd
import dev.tobi.manna.reminder.Reminders
import dev.tobi.manna.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val app: Application) {
    val text: TextProvider = AssetTextProvider(app)
    val plans = PlanRepository(app)
    private val db = MannaDb.create(app)
    val progress = ProgressRepository(db.progress())
    val settings = SettingsRepository(app)
    val backup = Backup(app, db, settings)
    /** Lives as long as the process – for small fire-and-forget jobs like rescheduling. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val updater = Updater(app, settings, scope)

    /** Call whenever something was read or reminder settings changed. */
    fun rescheduleReminders() {
        scope.launch { Reminders.reschedule(app, this@AppContainer) }
    }

    /**
     * Everything that happens when a section is finished – in a reading session or verse by verse:
     * counts for the garden, advances a re-read run, resets the „Nur 1 Vers“ cursor, unlocks the cards.
     * @return ids of newly unlocked cards.
     */
    suspend fun completeSection(plan: Plan, section: Section): List<String> {
        progress.completeSection(plan.id, section.id)
        settings.update { st ->
            val rereads = if (plan.id !in st.rereads) st.rereads else {
                val nextPos = plan.sections.indexOf(section) + 1
                if (nextPos < plan.sections.size) st.rereads + (plan.id to nextPos) else st.rereads - plan.id
            }
            st.copy(rereads = rereads, versePos = st.versePos - plan.id)
        }
        logReading(verses = 0, sections = 1)
        return progress.unlockCards(plan.id, section.cards)
    }

    suspend fun logReading(verses: Int, sections: Int) {
        progress.logReading(verses, sections)
        Reminders.reschedule(app, this)
    }
}

class MannaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Reminders.ensureChannel(this)
        container.scope.launch {
            container.progress.migrate()
            Dnd.end(this@MannaApp, container) // restore DND if the app died while reading
            Reminders.reschedule(this@MannaApp, container)
        }
    }
}
