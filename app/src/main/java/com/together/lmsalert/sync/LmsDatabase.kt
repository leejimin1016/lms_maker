package com.together.lmsalert.sync

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LmsSnapshot::class], version = 1, exportSchema = false)
abstract class LmsDatabase : RoomDatabase() {
    abstract fun snapshots(): SnapshotDao
}
