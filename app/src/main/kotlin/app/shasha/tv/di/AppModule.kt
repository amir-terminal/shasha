package app.shasha.tv.di

import android.content.Context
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
    /** Stremio account (VERIFY: unofficial API) behind an interface so it can be swapped or switched off. */
    /** Scores and fixtures: sample games in debug builds until a provider is chosen (VERIFY). */
    @Provides @Singleton
    fun sportsFeed(): app.shasha.core.sports.SportsFeed =
        if (app.shasha.tv.BuildConfig.DEBUG) app.shasha.core.sports.FakeSportsFeed() else app.shasha.core.sports.NoSportsFeed

    @Provides @Singleton
    fun stremioAccount(http: OkHttpClient): app.shasha.core.client.IStremioAccountClient =
        app.shasha.core.client.StremioAccountClient(http)
}
