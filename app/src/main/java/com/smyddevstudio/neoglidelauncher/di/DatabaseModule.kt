package com.smyddevstudio.neoglidelauncher.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.smyddevstudio.neoglidelauncher.data.local.NeoGlideDatabase
import com.smyddevstudio.neoglidelauncher.data.local.dao.AppDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE widgets ADD COLUMN pageIndex INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NeoGlideDatabase {
        return Room.databaseBuilder(
            context,
            NeoGlideDatabase::class.java,
            NeoGlideDatabase.DATABASE_NAME
        )
            .addMigrations(MIGRATION_4_5)
            .build()
    }

    @Provides
    fun provideAppDao(database: NeoGlideDatabase): AppDao {
        return database.appDao()
    }

    @Provides
    fun provideWidgetDao(database: NeoGlideDatabase): com.smyddevstudio.neoglidelauncher.data.local.dao.WidgetDao {
        return database.widgetDao()
    }

    @Provides
    fun provideHomeAppDao(database: NeoGlideDatabase): com.smyddevstudio.neoglidelauncher.data.local.dao.HomeAppDao {
        return database.homeAppDao()
    }

    @Provides
    fun provideFolderDao(database: NeoGlideDatabase): com.smyddevstudio.neoglidelauncher.data.local.dao.FolderDao {
        return database.folderDao()
    }

    @Provides
    fun provideCategoryDao(database: NeoGlideDatabase): com.smyddevstudio.neoglidelauncher.data.local.dao.CategoryDao {
        return database.categoryDao()
    }
}
