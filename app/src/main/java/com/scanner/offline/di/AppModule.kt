package com.scanner.offline.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.scanner.offline.data.db.AppDatabase
import com.scanner.offline.data.db.DocumentDao
import com.scanner.offline.data.repository.DocumentRepositoryImpl
import com.scanner.offline.domain.repository.DocumentRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** v1 → v2：documents 表新增收藏与回收站字段（保留既有数据） */
    private val MIGRATION_1_2: Migration = Migration1To2()

    private class Migration1To2 : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE documents ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE documents ADD COLUMN deletedAt INTEGER"
            )
        }
    }

    /** v2 → v3：pages 表新增 OCR 文本框坐标序列化字段 */
    private val MIGRATION_2_3: Migration = Migration2To3()

    private class Migration2To3 : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE pages ADD COLUMN ocrBlocksJson TEXT")
        }
    }

    /** v3 → v4：为文档列表排序、回收站过滤与封面页/最大页码查询补充复合索引 */
    private val MIGRATION_3_4: Migration = Migration3To4()

    private class Migration3To4 : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_documents_deletedAt` ON `documents` (`deletedAt`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_documents_deletedAt_isFavorite_updatedAt` " +
                    "ON `documents` (`deletedAt`, `isFavorite`, `updatedAt`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_pages_docId_index` ON `pages` (`docId`, `index`)"
            )
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, "scanner.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()

    @Provides
    fun provideDocumentDao(db: AppDatabase): DocumentDao = db.documentDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindDocumentRepository(impl: DocumentRepositoryImpl): DocumentRepository
}
