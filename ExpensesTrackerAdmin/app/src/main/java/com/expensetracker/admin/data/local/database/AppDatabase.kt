package com.expensetracker.admin.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.expensetracker.admin.data.local.dao.ExpenseDao
import com.expensetracker.admin.data.local.dao.ProjectDao
import com.expensetracker.admin.data.local.entity.ExpenseEntity
import com.expensetracker.admin.data.local.entity.ProjectEntity

@Database(
    entities = [
        ProjectEntity::class,
        ExpenseEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun projectDao(): ProjectDao
    abstract fun expenseDao(): ExpenseDao

    companion object {
        const val DATABASE_NAME = "expense_tracker_db"
    }
}
