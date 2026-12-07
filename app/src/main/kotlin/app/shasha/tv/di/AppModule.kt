package app.shasha.tv.di

import android.content.Context
import androidx.core.content.edit
import androidx.room.Room
import app.shasha.tv.BuildConfig
import app.shasha.tv.data.db.MIGRATION_1_2
import app.shasha.tv.data.db.MIGRATION_2_3
import app.shasha.tv.data.db.MIGRATION_3_4
import app.shasha.tv.data.db.MIGRATION_4_5
import app.shasha.tv.data.db.MIGRATION_5_6
import app.shasha.tv.data.db.MIGRATION_6_7
import app.shasha.tv.data.db.MIGRATION_7_8
import app.shasha.tv.data.db.MIGRATION_8_9
import app.shasha.tv.data.db.MIGRATION_9_10
import app.shasha.tv.data.db.ShashaDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): ShashaDatabase =
        Room.databaseBuilder(context, ShashaDatabase::class.java, "shasha.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, app.shasha.tv.data.db.MIGRATION_10_11).build()

    /** Shared client. No logging interceptor: request URLs can contain credentials. */
    @Provides @Singleton
    fun http(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            chain.proceed(if (req.header("User-Agent") == null) req.newBuilder().header("User-Agent", "Shasha/${BuildConfig.VERSION_NAME}").build() else req)
        }
        .build()
}

@Module
@InstallIn(SingletonComponent::class)
object ClientModule {
    /**
     * Scores and fixtures through the Shasha sports proxy (it holds the provider's key; the app has none): football,
     * then basketball, baseball, handball and volleyball. Without
     * a proxy address in the build: sample games in debug builds, none in release. The per-install budget only
     * guards against a runaway loop; the proxy protects the provider's daily allowance.
     */
    @Provides @Singleton
    fun sportsFeed(http: OkHttpClient, @ApplicationContext context: Context): app.shasha.core.sports.SportsFeed {
        val url = BuildConfig.SPORTS_PROXY_URL
        if (url.isBlank()) return if (BuildConfig.DEBUG) app.shasha.core.sports.FakeSportsFeed() else app.shasha.core.sports.NoSportsFeed
        val prefs = context.getSharedPreferences("sports_budget", Context.MODE_PRIVATE)
        // One runaway guard per sport ("" keeps football's original keys), as the provider counts each sport apart.
        fun budget(name: String): app.shasha.core.sports.RequestBudget {
            val store = object : app.shasha.core.sports.BudgetStore {
                override fun load(): Pair<String, Int>? = prefs.getString("${name}day", null)?.let { it to prefs.getInt("${name}used", 0) }
                override fun save(day: String, used: Int) { prefs.edit { putString("${name}day", day).putInt("${name}used", used) } }
            }
            return app.shasha.core.sports.RequestBudget(store, limit = 2_000, reserve = 100)
        }
        val token = BuildConfig.SPORTS_APP_TOKEN
        val football = app.shasha.core.sports.ApiFootballFeed.viaProxy(http, url, token, budget(""))
        val others = app.shasha.core.sports.ApiSportsGamesFeed.Sport.ALL.map { s ->
            app.shasha.core.sports.ApiSportsGamesFeed.viaProxy(http, url, token, s, budget("${s.path}_"))
        }
        return app.shasha.core.sports.CombinedSportsFeed(listOf(football) + others)
    }

    /** League page (table, matchdays, scorers) through the same proxy, with its own runaway guard; none without a proxy. */
    @Provides @Singleton
    fun leagueFeed(http: OkHttpClient, @ApplicationContext context: Context): app.shasha.core.sports.LeagueFeed {
        val url = BuildConfig.SPORTS_PROXY_URL
        if (url.isBlank()) return if (BuildConfig.DEBUG) app.shasha.core.sports.FakeLeagueFeed() else app.shasha.core.sports.LeagueFeed.None
        val prefs = context.getSharedPreferences("sports_budget", Context.MODE_PRIVATE)
        val store = object : app.shasha.core.sports.BudgetStore {
            override fun load(): Pair<String, Int>? = prefs.getString("league_day", null)?.let { it to prefs.getInt("league_used", 0) }
            override fun save(day: String, used: Int) { prefs.edit { putString("league_day", day).putInt("league_used", used) } }
        }
        val budget = app.shasha.core.sports.RequestBudget(store, limit = 500, reserve = 20)
        return app.shasha.core.sports.ApiFootballLeague.viaProxy(http, url, BuildConfig.SPORTS_APP_TOKEN, budget)
    }

    /** Teams to follow, through the same proxy; without one, searches find nothing and popular teams come from the games. */
    @Provides @Singleton
    fun teamDirectory(http: OkHttpClient): app.shasha.core.sports.TeamDirectory =
        app.shasha.core.sports.TeamDirectory.viaProxy(http, BuildConfig.SPORTS_PROXY_URL, BuildConfig.SPORTS_APP_TOKEN)

    /** Stremio account (VERIFY: unofficial API) behind an interface so it can be swapped or switched off. */
    @Provides @Singleton
    fun stremioAccount(http: OkHttpClient): app.shasha.core.client.IStremioAccountClient =
        app.shasha.core.client.StremioAccountClient(http)
}
