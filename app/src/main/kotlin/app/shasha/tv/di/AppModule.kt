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
        Room.databaseBuilder(context, ShashaDatabase::class.java, "shasha.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8).build()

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
     * Scores and fixtures: API-Football with the built-in key when the build has one; otherwise sample games in
     * debug builds and none in release. The day's request count is kept across restarts (100 a day, every install).
     */
    @Provides @Singleton
    fun sportsFeed(http: OkHttpClient, @ApplicationContext context: Context): app.shasha.core.sports.SportsFeed {
        val key = BuildConfig.SPORTS_API_KEY
        if (key.isBlank()) return if (BuildConfig.DEBUG) app.shasha.core.sports.FakeSportsFeed() else app.shasha.core.sports.NoSportsFeed
        val prefs = context.getSharedPreferences("sports_budget", Context.MODE_PRIVATE)
        val store = object : app.shasha.core.sports.BudgetStore {
            override fun load(): Pair<String, Int>? = prefs.getString("day", null)?.let { it to prefs.getInt("used", 0) }
            override fun save(day: String, used: Int) { prefs.edit { putString("day", day).putInt("used", used) } }
        }
        return app.shasha.core.sports.ApiFootballFeed(http, key, app.shasha.core.sports.RequestBudget(store))
    }

    /** Stremio account (VERIFY: unofficial API) behind an interface so it can be swapped or switched off. */
    @Provides @Singleton
    fun stremioAccount(http: OkHttpClient): app.shasha.core.client.IStremioAccountClient =
        app.shasha.core.client.StremioAccountClient(http)
}
