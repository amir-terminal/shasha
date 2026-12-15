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
        Room.databaseBuilder(context, ShashaDatabase::class.java, "shasha.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, app.shasha.tv.data.db.MIGRATION_10_11, app.shasha.tv.data.db.MIGRATION_11_12).build()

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
     * The Shasha sports proxy client (ESPN's public data in the proxy's own format; the app knows nothing of ESPN).
     * Null without a proxy address in the build.
     */
    @Provides @Singleton
    fun shashaSports(http: OkHttpClient): app.shasha.core.sports.ShashaSports? =
        BuildConfig.SPORTS_PROXY_URL.takeIf { it.isNotBlank() }?.let { app.shasha.core.sports.ShashaSports.viaProxy(http, it, BuildConfig.SPORTS_APP_TOKEN) }

    /** Scores and fixtures; without a proxy: sample games in debug builds, none in release. */
    @Provides @Singleton
    fun sportsFeed(sports: app.shasha.core.sports.ShashaSports?): app.shasha.core.sports.SportsFeed =
        sports ?: if (BuildConfig.DEBUG) app.shasha.core.sports.FakeSportsFeed() else app.shasha.core.sports.NoSportsFeed

    /** 10.4 The Games: no provider has them yet (ESPN has no Olympics feed); the debug demo shows sample data. */
    @Provides @Singleton
    fun gamesFeed(): app.shasha.core.sports.GamesFeed = app.shasha.core.sports.NoGamesFeed

    /** League page (table, rounds, scorers) and Team page; without a proxy: a sample league in debug builds. */
    @Provides @Singleton
    fun leagueFeed(sports: app.shasha.core.sports.ShashaSports?): app.shasha.core.sports.LeagueFeed =
        sports ?: if (BuildConfig.DEBUG) app.shasha.core.sports.FakeLeagueFeed() else app.shasha.core.sports.LeagueFeed.None

    /** Teams to follow; without a proxy, searches find nothing and popular teams come from the games. */
    @Provides @Singleton
    fun teamDirectory(sports: app.shasha.core.sports.ShashaSports?): app.shasha.core.sports.TeamDirectory =
        app.shasha.core.sports.TeamDirectory(sports)

    /** Stremio account (VERIFY: unofficial API) behind an interface so it can be swapped or switched off. */
    @Provides @Singleton
    fun stremioAccount(http: OkHttpClient): app.shasha.core.client.IStremioAccountClient =
        app.shasha.core.client.StremioAccountClient(http)
}
