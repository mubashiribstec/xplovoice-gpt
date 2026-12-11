package com.xplovoice.app.di

import android.content.Context
import androidx.room.Room
import com.google.gson.Gson
import com.xplovoice.app.api.GeminiApiService
import com.xplovoice.app.api.VercelApiService
import com.xplovoice.app.data.local.XploDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideGson(): Gson = Gson()

    @Provides @Singleton
    fun provideOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton @Named("vercel")
    fun provideVercelRetrofit(client: OkHttpClient, gson: Gson): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://ai-gateway.vercel.sh/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

    @Provides @Singleton @Named("gemini")
    fun provideGeminiRetrofit(client: OkHttpClient, gson: Gson): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

    @Provides @Singleton
    fun provideVercelService(@Named("vercel") retrofit: Retrofit): VercelApiService =
        retrofit.create(VercelApiService::class.java)

    @Provides @Singleton
    fun provideGeminiService(@Named("gemini") retrofit: Retrofit): GeminiApiService =
        retrofit.create(GeminiApiService::class.java)

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): XploDatabase =
        Room.databaseBuilder(ctx, XploDatabase::class.java, "xplovoice.db")
            .build()

    @Provides fun provideScheduledCallDao(db: XploDatabase) = db.scheduledCallDao()
    @Provides fun provideCallRecordDao(db: XploDatabase)    = db.callRecordDao()
    @Provides fun provideMemoryDao(db: XploDatabase)        = db.memoryDao()
    @Provides fun provideSkillDao(db: XploDatabase)         = db.skillDao()
    @Provides fun provideImprovementLogDao(db: XploDatabase)= db.improvementLogDao()
}
